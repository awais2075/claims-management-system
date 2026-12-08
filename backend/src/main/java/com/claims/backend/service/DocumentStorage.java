package com.claims.backend.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Keeps uploaded files outside the database (4.7), on the local disk under
 * {@code claims.storage.documents-dir}. Keys are made by the app ({claimId}/{random id}),
 * never from file names, so a key can't point outside the folder. Swap for object
 * storage (e.g. S3) when deployed.
 */
@Component
public class DocumentStorage {

    public record Stored(long sizeBytes, String sha256) {
    }

    private final Path root;

    public DocumentStorage(@Value("${claims.storage.documents-dir}") Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    public Stored store(String key, InputStream content) {
        var target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            var digest = MessageDigest.getInstance("SHA-256");
            try (var in = new DigestInputStream(content, digest)) {
                var size = Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                return new Stored(size, HexFormat.of().formatHex(digest.digest()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't store document " + key, e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Resource open(String key) {
        return new FileSystemResource(resolve(key));
    }

    public void deleteQuietly(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException ignored) {
            // Best effort: an orphan file is harmless.
        }
    }

    private Path resolve(String key) {
        var path = root.resolve(key).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Bad storage key");
        }
        return path;
    }
}
