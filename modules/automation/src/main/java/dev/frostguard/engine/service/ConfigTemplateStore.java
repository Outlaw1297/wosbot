package dev.frostguard.engine.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import dev.frostguard.api.configs.ConfigTemplateDocument;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.runtime.WorkspacePaths;

/**
 * Workspace JSON store for Program and Task templates under {@code config/}.
 */
public final class ConfigTemplateStore {

    private static final long MAX_FILE_SIZE_BYTES = 2L * 1024 * 1024;
    private static final int MAX_NAME_LENGTH = 80;

    private final ObjectMapper mapper;
    private final Path rootDirectory;
    private final ConfigTemplateDocument.Kind kind;

    public ConfigTemplateStore(ConfigTemplateDocument.Kind kind) {
        this(kind, defaultDirectory(kind));
    }

    public ConfigTemplateStore(ConfigTemplateDocument.Kind kind, Path rootDirectory) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.rootDirectory = Objects.requireNonNull(rootDirectory, "rootDirectory");
        this.mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    }

    public static Path defaultDirectory(ConfigTemplateDocument.Kind kind) {
        String folder = kind == ConfigTemplateDocument.Kind.program
                ? "program-templates"
                : "task-templates";
        return WorkspacePaths.current().config().resolve(folder);
    }

    public List<ConfigTemplateDocument> list() throws IOException {
        ensureRoot();
        List<ConfigTemplateDocument> documents = new ArrayList<>();
        try (Stream<Path> stream = Files.list(rootDirectory)) {
            stream.filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(path -> {
                        try {
                            documents.add(read(path));
                        } catch (IOException ignored) {
                            // Skip unreadable files; list remains best-effort.
                        }
                    });
        }
        return documents;
    }

    public Optional<ConfigTemplateDocument> findByName(String name) throws IOException {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        Path path = rootDirectory.resolve(slugify(name) + ".json");
        if (!Files.isRegularFile(path)) {
            return Optional.empty();
        }
        return Optional.of(read(path));
    }

    public ConfigTemplateDocument save(ConfigTemplateDocument document, boolean overwrite) throws IOException {
        Objects.requireNonNull(document, "document");
        validate(document);
        ensureRoot();
        Path path = rootDirectory.resolve(slugify(document.getName()) + ".json");
        if (Files.exists(path) && !overwrite) {
            throw new IOException("Template already exists: " + document.getName());
        }
        document.setKind(kind);
        document.setFormatVersion(ConfigTemplateDocument.FORMAT_VERSION);
        document.setConfigs(toEligibleEntries(document));
        mapper.writeValue(path.toFile(), document);
        return document;
    }

    public boolean remove(String name) throws IOException {
        if (name == null || name.isBlank()) {
            return false;
        }
        Path path = rootDirectory.resolve(slugify(name) + ".json");
        return Files.deleteIfExists(path);
    }

    public ConfigTemplateDocument read(Path path) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_FILE_SIZE_BYTES) {
            throw new IOException("Template file must be a regular JSON file no larger than 2 MB");
        }
        ConfigTemplateDocument document = mapper.readValue(path.toFile(), ConfigTemplateDocument.class);
        validate(document);
        if (document.getKind() != kind) {
            throw new IOException("Template kind mismatch: expected " + kind + " but was " + document.getKind());
        }
        document.setConfigs(toEligibleEntries(document));
        return document;
    }

    private void validate(ConfigTemplateDocument document) throws IOException {
        if (document.getFormatVersion() != ConfigTemplateDocument.FORMAT_VERSION) {
            throw new IOException("Unsupported template version: " + document.getFormatVersion());
        }
        if (document.getName() == null || document.getName().isBlank()) {
            throw new IOException("Template name is required");
        }
        if (document.getName().trim().length() > MAX_NAME_LENGTH) {
            throw new IOException("Template name must be at most " + MAX_NAME_LENGTH + " characters");
        }
        if (document.getKind() == null) {
            document.setKind(kind);
        }
        if (kind == ConfigTemplateDocument.Kind.program && document.getProfileEnabled() == null) {
            throw new IOException("Program templates require profileEnabled");
        }
        if (document.getConfigs() != null) {
            for (ConfigTemplateDocument.ConfigEntry entry : document.getConfigs()) {
                if (entry == null || entry.getName() == null || entry.getValue() == null) {
                    throw new IOException("Each config entry requires a name and value");
                }
                ConfigurationKeyEnum key = ConfigurationKeyEnum.fromName(entry.getName());
                if (key == null) {
                    throw new IOException("Unknown configuration: " + entry.getName());
                }
                if (key.getType() == Boolean.class
                        && !entry.getValue().equalsIgnoreCase("true")
                        && !entry.getValue().equalsIgnoreCase("false")) {
                    throw new IOException("Invalid boolean value for " + entry.getName());
                }
            }
        }
    }

    private List<ConfigTemplateDocument.ConfigEntry> toEligibleEntries(ConfigTemplateDocument document) {
        List<ConfigTemplateDocument.ConfigEntry> entries = new ArrayList<>();
        document.eligibleConfigMap().forEach((key, value) ->
                entries.add(new ConfigTemplateDocument.ConfigEntry(key.name(), value)));
        return entries;
    }

    private void ensureRoot() throws IOException {
        Files.createDirectories(rootDirectory);
    }

    static String slugify(String name) {
        String trimmed = name.trim().toLowerCase(Locale.ROOT);
        StringBuilder slug = new StringBuilder(trimmed.length());
        boolean pendingDash = false;
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                if (pendingDash && slug.length() > 0) {
                    slug.append('-');
                }
                slug.append(ch);
                pendingDash = false;
            } else {
                pendingDash = true;
            }
        }
        String result = slug.toString();
        if (result.isBlank()) {
            result = "template-" + Integer.toHexString(
                    name.getBytes(StandardCharsets.UTF_8).length * 31 + name.hashCode());
        }
        return result;
    }
}
