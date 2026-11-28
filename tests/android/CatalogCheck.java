package org.goldenballoon.mobile;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;

public final class CatalogCheck {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("usage: CatalogCheck <output.tsv>");
        }
        HashSet<String> names = new HashSet<>();
        Path output = Paths.get(args[0]);
        try (BufferedWriter writer = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            for (SettingsCatalog.Entry e : SettingsCatalog.ALL) {
                if (!names.add(e.name)) {
                    throw new IllegalStateException("Duplicate: " + e.name);
                }
                writer.write(e.name);
                writer.write('\t');
                writer.write("@schema");
                writer.newLine();
                if (e.choices != null) {
                    for (String s : e.choices) {
                        int separator = s.indexOf('|');
                        if (separator <= 0) {
                            throw new IllegalStateException("Malformed option for " + e.name + ": " + s);
                        }
                        writer.write(e.name);
                        writer.write('\t');
                        writer.write(s.substring(0, separator));
                        writer.newLine();
                    }
                }
            }
        }
    }
}
