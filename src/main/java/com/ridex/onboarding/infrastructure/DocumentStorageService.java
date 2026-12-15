package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.ResourceNotFoundException;
import com.ridex.onboarding.domain.ValidationException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Stores and serves uploaded onboarding documents on local disk with path-traversal guards. */
public class DocumentStorageService {
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "png", "jpg", "jpeg", "webp");
    private final Path rootDir;

    public DocumentStorageService(Path rootDir) {
        this.rootDir = rootDir.toAbsolutePath().normalize();
    }

    public StoredFile store(UUID driverId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ValidationException("Please select a non-empty file to upload");
        }
        String original = file.getOriginalFilename();
        String safeName = sanitizeFilename(original);
        String ext = extensionOf(safeName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new ValidationException("Unsupported file type. Allowed: PDF, PNG, JPG, JPEG, WEBP");
        }
        String storedName = UUID.randomUUID() + "-" + safeName;
        Path driverDir = rootDir.resolve(driverId.toString()).normalize();
        Path target = driverDir.resolve(storedName).normalize();
        if (!target.startsWith(driverDir)) {
            throw new ValidationException("Invalid filename");
        }
        try {
            Files.createDirectories(driverDir);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return new StoredFile(storedName, "/api/v1/drivers/" + driverId + "/files/" + storedName, target);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not store uploaded file", ex);
        }
    }

    public void deleteQuietly(Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) { }
    }

    public LoadedFile load(UUID driverId, String storedName) {
        if (storedName == null || storedName.contains("/") || storedName.contains("\\") || storedName.contains("..")) {
            throw new ResourceNotFoundException("File not found");
        }
        Path driverDir = rootDir.resolve(driverId.toString()).normalize();
        Path target = driverDir.resolve(storedName).normalize();
        if (!target.startsWith(driverDir) || !Files.isRegularFile(target)) {
            throw new ResourceNotFoundException("File not found");
        }
        MediaType type = mediaTypeFor(storedName);
        return new LoadedFile(new FileSystemResource(target), type, storedName);
    }

    private static String sanitizeFilename(String raw) {
        String name = raw == null ? "document.pdf" : Path.of(raw).getFileName().toString();
        String cleaned = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (cleaned.length() > 80) {
            String ext = extensionOf(cleaned);
            cleaned = cleaned.substring(0, 70) + (ext.isEmpty() ? "" : "." + ext);
        }
        return cleaned.isBlank() ? "document.pdf" : cleaned;
    }

    private static String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 || dot == filename.length() - 1 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static MediaType mediaTypeFor(String name) {
        return switch (extensionOf(name)) {
            case "pdf" -> MediaType.APPLICATION_PDF;
            case "png" -> MediaType.IMAGE_PNG;
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
            case "webp" -> MediaType.parseMediaType("image/webp");
            default -> MediaType.APPLICATION_OCTET_STREAM;
        };
    }

    public record StoredFile(String storedName, String fileRef, Path path) { }

    public record LoadedFile(Resource resource, MediaType mediaType, String filename) { }
}
