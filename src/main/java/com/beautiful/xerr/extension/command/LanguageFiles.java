package com.beautiful.xerr.extension.command;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Loads an editable language file and its packaged fallbacks through Bukkit YAML. */
public final class LanguageFiles {
    public static final String DEFAULT_LOCALE = "zh_CN";
    private static final Pattern LOCALE_NAME = Pattern.compile("[A-Za-z]{2,3}(?:_[A-Za-z0-9]{2,8})?");
    private final List<YamlConfiguration> sources;

    private LanguageFiles(List<YamlConfiguration> sources) {
        this.sources = List.copyOf(sources);
    }

    public static LanguageFiles load(JavaPlugin plugin, String directory, String requestedLocale, File legacyDirectory) {
        var locale = requestedLocale != null && LOCALE_NAME.matcher(requestedLocale).matches()
                ? requestedLocale : DEFAULT_LOCALE;
        List<YamlConfiguration> sources = new ArrayList<>();
        addLocale(plugin, directory, locale, legacyDirectory, sources);
        if (!locale.equals(DEFAULT_LOCALE)) addLocale(plugin, directory, DEFAULT_LOCALE, legacyDirectory, sources);
        return new LanguageFiles(sources);
    }

    private static void addLocale(JavaPlugin plugin, String directory, String locale, File legacyDirectory,
                                  List<YamlConfiguration> sources) {
        var name = locale + ".yml";
        var resource = directory + "/" + name;
        var file = new File(plugin.getDataFolder(), resource).toPath();
        var legacy = legacyDirectory == null ? null : new File(legacyDirectory, name).toPath();
        try (var bundled = plugin.getResource(resource)) {
            if (Files.notExists(file) && (bundled != null || legacy != null && Files.isRegularFile(legacy))) {
                try {
                    Files.createDirectories(file.getParent());
                    if (legacy != null && Files.isRegularFile(legacy)) Files.copy(legacy, file);
                    else if (bundled != null) plugin.saveResource(resource, false);
                } catch (IOException | RuntimeException ex) {
                    plugin.getLogger().warning("无法初始化语言文件 " + resource + " · " + ex.getMessage());
                }
            }
            if (Files.isRegularFile(file)) {
                try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    sources.add(YamlConfiguration.loadConfiguration(reader));
                } catch (IOException | RuntimeException ex) {
                    plugin.getLogger().warning("无法读取语言文件 " + resource + " · " + ex.getMessage());
                }
            }
            if (bundled != null) {
                try (var reader = new InputStreamReader(bundled, StandardCharsets.UTF_8)) {
                    sources.add(YamlConfiguration.loadConfiguration(reader));
                }
            }
        } catch (IOException | RuntimeException ex) {
            plugin.getLogger().warning("无法读取内置语言 " + resource + " · " + ex.getMessage());
        }
    }

    public Object get(String key) {
        for (var source : sources) {
            if (!source.contains(key)) continue;
            var value = source.get(key);
            if (value instanceof String || value instanceof List<?>) return value;
        }
        return null;
    }

    public String text(String key) {
        var value = get(key);
        return value instanceof String string ? string : key;
    }
}
