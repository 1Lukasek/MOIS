package cz.fitplanner.exercises.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Czech exercise descriptions from exercise-descriptions-cs.csv (id;text). The text is plain,
 * one paragraph or list item per line written as \n, a backslash as \\. Exercises missing from
 * the file keep the English plain text from Wger.
 */
@Component
public class ExerciseDescriptions {

    static final String RESOURCE = "exercise-descriptions-cs.csv";

    record Row(int id, String text) {
    }

    private final Map<Integer, String> czech = new HashMap<>();
    private final String fingerprint;

    public ExerciseDescriptions() {
        List<Row> rows;
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            rows = read(in);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read " + RESOURCE, ex);
        }
        for (Row row : rows) {
            if (czech.put(row.id(), row.text()) != null) {
                throw new IllegalStateException(RESOURCE + ": duplicate id " + row.id());
            }
        }
        fingerprint = CatalogFingerprint.of(rows.stream().map(r -> r.id() + ";" + r.text()).toArray(String[]::new));
    }

    /** Czech description if translated, otherwise the English plain text from Wger (may be null). */
    public String resolve(int id, String english) {
        String cs = czech.get(id);
        return cs != null ? cs : english;
    }

    public boolean isTranslated(int id) {
        return czech.containsKey(id);
    }

    String fingerprint() {
        return fingerprint;
    }

    static List<Row> read(InputStream in) throws IOException {
        List<Row> rows = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        int number = 0;
        while ((line = reader.readLine()) != null) {
            number++;
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            int separator = line.indexOf(';');
            if (separator < 1) {
                throw new IllegalStateException(RESOURCE + " line " + number + ": expected id;text");
            }
            String text = unescape(line.substring(separator + 1)).strip();
            if (text.isEmpty()) {
                throw new IllegalStateException(RESOURCE + " line " + number + ": empty text");
            }
            rows.add(new Row(Integer.parseInt(line.substring(0, separator).trim()), text));
        }
        return rows;
    }

    static String unescape(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                out.append(next == 'n' ? '\n' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
