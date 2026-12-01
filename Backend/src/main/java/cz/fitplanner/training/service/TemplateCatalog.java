package cz.fitplanner.training.service;

import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.training.entity.DayType;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.MuscleGroup;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Curated training templates, read from three resource files (";" separated, "#" comments):
 * <ul>
 *   <li>training-setups.csv: setup;rank;requires;title. Equipment setups, richest first. requires = "GYM"
 *       (gym flag) and/or wger equipment ids joined by "+". The last setup requires nothing.</li>
 *   <li>training-splits.csv: days;goal;weekdays;week. Day types of a week for a number of days, goal "*" = any.</li>
 *   <li>training-templates.csv: variant;order;exercise_id;role;min_level;groups;name. One variant per
 *       day type and setup (CHEST_TRICEPS/GYM), rows are wger exercise ids in priority order. The name column
 *       is only there for reviewers.</li>
 * </ul>
 * A day type without a variant for a setup falls back to the next poorer setup. Equipment requirements live in
 * the setups, not on exercises, because wger equipment data is incomplete (machines have none).
 */
@Component
public class TemplateCatalog {

    static final String SETUPS_RESOURCE = "training-setups.csv";
    static final String SPLITS_RESOURCE = "training-splits.csv";
    static final String TEMPLATES_RESOURCE = "training-templates.csv";

    /** requires: gym flag and/or wger equipment ids the user must have. */
    public record Setup(String key, int rank, String title, boolean gym, Set<Integer> equipment) {

        boolean satisfiedBy(boolean gymAccess, Set<Integer> owned) {
            return (!gym || gymAccess) && owned.containsAll(equipment);
        }
    }

    public record Slot(int exerciseId, ExerciseRole role, ExperienceLevel minLevel, Set<MuscleGroup> groups) {
    }

    /** weekdays are ISO (1 = Monday), one per day type. */
    public record Week(List<DayType> days, List<Integer> weekdays) {
    }

    private record Line(int number, String[] cols) {
    }

    private final List<Setup> setups;
    private final Map<String, List<Slot>> variants;
    private final Map<String, Week> weeks;

    public TemplateCatalog() {
        this(open(SETUPS_RESOURCE), open(SPLITS_RESOURCE), open(TEMPLATES_RESOURCE));
    }

    TemplateCatalog(InputStream setupsCsv, InputStream splitsCsv, InputStream templatesCsv) {
        setups = readSetups(setupsCsv);
        weeks = readWeeks(splitsCsv);
        variants = readVariants(templatesCsv, setups);
        validate();
    }

    /** First setup, richest first, whose requirements the user meets. */
    public Setup chooseSetup(boolean gymAccess, Set<Integer> equipmentIds) {
        return setups.stream().filter(s -> s.satisfiedBy(gymAccess, equipmentIds)).findFirst()
                .orElseThrow(() -> new IllegalStateException("No equipment setup matches"));
    }

    /** Rows of the day type for the setup, or for the next poorer setup that has a variant. Empty if none. */
    public List<Slot> slots(DayType type, Setup setup) {
        for (int i = setups.indexOf(setup); i < setups.size(); i++) {
            List<Slot> slots = variants.get(type + "/" + setups.get(i).key());
            if (slots != null) {
                return slots;
            }
        }
        return List.of();
    }

    /** Week for the number of days, goal-specific if there is one, else the generic one. */
    public Week week(int days, Goal goal) {
        Week week = weeks.get(days + "/" + goal);
        return week != null ? week : weeks.get(days + "/*");
    }

    public List<Setup> setups() {
        return setups;
    }

    /** Every exercise id used by any variant. */
    public Set<Integer> exerciseIds() {
        Set<Integer> ids = new HashSet<>();
        variants.values().forEach(slots -> slots.forEach(s -> ids.add(s.exerciseId())));
        return ids;
    }

    Map<String, List<Slot>> variants() {
        return variants;
    }

    Map<String, Week> weeks() {
        return weeks;
    }

    private void validate() {
        Setup poorest = setups.getLast();
        Set<DayType> used = EnumSet.noneOf(DayType.class);
        weeks.values().forEach(w -> used.addAll(w.days()));
        for (DayType type : used) {
            if (!variants.containsKey(type + "/" + poorest.key())) {
                throw new IllegalStateException(
                        TEMPLATES_RESOURCE + ": missing variant " + type + "/" + poorest.key()
                                + " (the poorest setup needs every day type used in " + SPLITS_RESOURCE + ")");
            }
        }
        for (int days = 1; days <= 7; days++) {
            if (!weeks.containsKey(days + "/*")) {
                throw new IllegalStateException(SPLITS_RESOURCE + ": no generic (*) row for " + days + " days");
            }
        }
    }

    private static List<Setup> readSetups(InputStream in) {
        List<Setup> result = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        Set<Integer> ranks = new HashSet<>();
        for (Line line : lines(in, SETUPS_RESOURCE, 4)) {
            String[] c = line.cols();
            if (!c[0].matches("[A-Z][A-Z_]*") || !keys.add(c[0])) {
                throw fail(SETUPS_RESOURCE, line, "setup key must be unique upper case, got '" + c[0] + "'");
            }
            int rank = integer(SETUPS_RESOURCE, line, c[1]);
            if (!ranks.add(rank)) {
                throw fail(SETUPS_RESOURCE, line, "duplicate rank " + rank);
            }
            boolean gym = false;
            Set<Integer> equipment = new TreeSet<>();
            if (!c[2].isEmpty()) {
                for (String token : c[2].split("\\+")) {
                    if (token.trim().equals("GYM")) {
                        gym = true;
                    } else {
                        equipment.add(integer(SETUPS_RESOURCE, line, token.trim()));
                    }
                }
            }
            result.add(new Setup(c[0], rank, c[3], gym, Set.copyOf(equipment)));
        }
        result.sort(Comparator.comparingInt(Setup::rank));
        if (result.isEmpty()) {
            throw new IllegalStateException(SETUPS_RESOURCE + ": no setups");
        }
        Setup poorest = result.getLast();
        if (poorest.gym() || !poorest.equipment().isEmpty()) {
            throw new IllegalStateException(SETUPS_RESOURCE + ": the last setup must require nothing");
        }
        return List.copyOf(result);
    }

    private static Map<String, Week> readWeeks(InputStream in) {
        Map<String, Week> result = new HashMap<>();
        for (Line line : lines(in, SPLITS_RESOURCE, 4)) {
            String[] c = line.cols();
            int days = integer(SPLITS_RESOURCE, line, c[0]);
            if (days < 1 || days > 7) {
                throw fail(SPLITS_RESOURCE, line, "days must be 1 to 7");
            }
            if (!c[1].equals("*")) {
                enumValue(Goal.class, SPLITS_RESOURCE, line, c[1]);
            }
            List<Integer> weekdays = new ArrayList<>();
            for (String d : c[2].split(",")) {
                weekdays.add(integer(SPLITS_RESOURCE, line, d.trim()));
            }
            List<DayType> types = new ArrayList<>();
            for (String t : c[3].split(",")) {
                types.add(enumValue(DayType.class, SPLITS_RESOURCE, line, t.trim()));
            }
            if (types.size() != days || weekdays.size() != days) {
                throw fail(SPLITS_RESOURCE, line, "expected " + days + " weekdays and " + days + " day types");
            }
            for (int i = 0; i < days; i++) {
                int weekday = weekdays.get(i);
                if (weekday < 1 || weekday > 7 || (i > 0 && weekday <= weekdays.get(i - 1))) {
                    throw fail(SPLITS_RESOURCE, line, "weekdays must be increasing numbers 1 to 7");
                }
            }
            if (result.put(days + "/" + c[1], new Week(List.copyOf(types), List.copyOf(weekdays))) != null) {
                throw fail(SPLITS_RESOURCE, line, "duplicate row for " + days + " days, goal " + c[1]);
            }
        }
        return result;
    }

    private static Map<String, List<Slot>> readVariants(InputStream in, List<Setup> setups) {
        Set<String> setupKeys = new HashSet<>();
        setups.forEach(s -> setupKeys.add(s.key()));
        Map<String, Map<Integer, Slot>> byVariant = new LinkedHashMap<>();
        Map<String, Set<Integer>> exercisesByVariant = new HashMap<>();
        for (Line line : lines(in, TEMPLATES_RESOURCE, 7)) {
            String[] c = line.cols();
            String[] variant = c[0].split("/");
            if (variant.length != 2 || !setupKeys.contains(variant[1])) {
                throw fail(TEMPLATES_RESOURCE, line, "variant must be DAYTYPE/SETUP with a known setup, got '" + c[0] + "'");
            }
            DayType type = enumValue(DayType.class, TEMPLATES_RESOURCE, line, variant[0]);
            int order = integer(TEMPLATES_RESOURCE, line, c[1]);
            int exerciseId = integer(TEMPLATES_RESOURCE, line, c[2]);
            ExerciseRole role = enumValue(ExerciseRole.class, TEMPLATES_RESOURCE, line, c[3]);
            ExperienceLevel minLevel = c[4].isEmpty() ? null
                    : enumValue(ExperienceLevel.class, TEMPLATES_RESOURCE, line, c[4]);
            Set<MuscleGroup> groups = EnumSet.noneOf(MuscleGroup.class);
            for (String g : c[5].split("\\+")) {
                groups.add(enumValue(MuscleGroup.class, TEMPLATES_RESOURCE, line, g.trim()));
            }
            if ((type == DayType.CARDIO) != (role == ExerciseRole.CARDIO)) {
                throw fail(TEMPLATES_RESOURCE, line, "role CARDIO is for CARDIO days and only for them");
            }
            Slot slot = new Slot(exerciseId, role, minLevel, Set.copyOf(groups));
            if (byVariant.computeIfAbsent(c[0], k -> new HashMap<>()).put(order, slot) != null) {
                throw fail(TEMPLATES_RESOURCE, line, "duplicate order " + order + " in " + c[0]);
            }
            if (!exercisesByVariant.computeIfAbsent(c[0], k -> new HashSet<>()).add(exerciseId)) {
                throw fail(TEMPLATES_RESOURCE, line, "exercise " + exerciseId + " twice in " + c[0]);
            }
        }
        Map<String, List<Slot>> result = new HashMap<>();
        byVariant.forEach((name, slots) -> {
            List<Slot> ordered = slots.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).toList();
            boolean cardio = name.startsWith(DayType.CARDIO + "/");
            boolean hasBasicMain = ordered.stream()
                    .anyMatch(s -> s.role() == ExerciseRole.MAIN && s.minLevel() == null);
            if (!cardio && !hasBasicMain) {
                throw new IllegalStateException(
                        TEMPLATES_RESOURCE + ": " + name + " needs a MAIN row without min_level");
            }
            result.put(name, ordered);
        });
        return result;
    }

    private static List<Line> lines(InputStream in, String resource, int columns) {
        List<Line> result = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String text;
            int number = 0;
            while ((text = reader.readLine()) != null) {
                number++;
                if (number == 1 && text.startsWith("﻿")) {
                    text = text.substring(1);
                }
                if (text.isBlank() || text.startsWith("#")) {
                    continue;
                }
                String[] cols = text.split(";", -1);
                if (cols.length != columns) {
                    throw fail(resource, new Line(number, cols), "expected " + columns + " columns");
                }
                for (int i = 0; i < cols.length; i++) {
                    cols[i] = cols[i].trim();
                }
                result.add(new Line(number, cols));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read " + resource, ex);
        }
        return result;
    }

    private static InputStream open(String resource) {
        try {
            return new ClassPathResource(resource).getInputStream();
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read " + resource, ex);
        }
    }

    private static int integer(String resource, Line line, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            throw fail(resource, line, "'" + value + "' is not a number");
        }
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String resource, Line line, String value) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw fail(resource, line, "'" + value + "' is not a " + type.getSimpleName());
        }
    }

    private static IllegalStateException fail(String resource, Line line, String message) {
        return new IllegalStateException(resource + " line " + line.number() + ": " + message);
    }
}
