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
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Czech(-English) exercise names from exercise-names-cs.csv (id;english;czech), written the way Czech
 * fitness sites say them: gym terms stay English (Bench press), basics are Czech (Dřepy), equipment
 * is a Czech suffix (s jednoručkami). An empty czech column excludes the exercise (duplicates,
 * non-exercises). Ids missing from the file keep their cleaned English name.
 */
@Component
public class ExerciseNames {

    static final String RESOURCE = "exercise-names-cs.csv";

    private static final Pattern CUSTOM = Pattern.compile("\\s*\\(custom\\)", Pattern.CASE_INSENSITIVE);

    record Row(int id, String english, String czech) {
    }

    private final Map<Integer, String> czech = new HashMap<>();
    private final String fingerprint;

    public ExerciseNames() {
        List<Row> rows;
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            rows = read(in);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read " + RESOURCE, ex);
        }
        for (Row row : rows) {
            if (czech.put(row.id(), row.czech()) != null) {
                throw new IllegalStateException(RESOURCE + ": duplicate id " + row.id());
            }
        }
        fingerprint = CatalogFingerprint.of(rows.stream().map(r -> r.id() + ";" + r.czech()).toArray(String[]::new));
    }

    /** Display name for the exercise, or null when it is excluded from the catalog. */
    public String resolve(int id, String english) {
        String cs = czech.get(id);
        if (cs == null) {
            return cleanEnglish(english);
        }
        return cs.isEmpty() ? null : cs;
    }

    String fingerprint() {
        return fingerprint;
    }

    static String cleanEnglish(String name) {
        String s = CUSTOM.matcher(name).replaceAll("").replace("�", "");
        s = s.replaceAll("\\s+", " ").trim();
        return s.endsWith(":") ? s.substring(0, s.length() - 1).trim() : s;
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
            String[] cols = line.split(";", -1);
            if (cols.length != 3) {
                throw new IllegalStateException(RESOURCE + " line " + number + ": expected id;english;czech");
            }
            rows.add(new Row(Integer.parseInt(cols[0].trim()), cols[1].trim(), cols[2].trim()));
        }
        return rows;
    }
}
