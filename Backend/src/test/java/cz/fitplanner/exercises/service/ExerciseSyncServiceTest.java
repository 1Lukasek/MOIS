package cz.fitplanner.exercises.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.exercises.entity.Equipment;
import cz.fitplanner.exercises.entity.Exercise;
import cz.fitplanner.exercises.entity.ExerciseCategory;
import cz.fitplanner.exercises.entity.Muscle;
import cz.fitplanner.exercises.repository.EquipmentRepository;
import cz.fitplanner.exercises.repository.ExerciseCategoryRepository;
import cz.fitplanner.exercises.repository.ExerciseRepository;
import cz.fitplanner.exercises.repository.MuscleRepository;
import cz.fitplanner.exercises.wger.WgerClient;
import cz.fitplanner.exercises.wger.WgerDtos.ExerciseDto;
import cz.fitplanner.exercises.wger.WgerDtos.MuscleDto;
import cz.fitplanner.exercises.wger.WgerDtos.NamedDto;
import cz.fitplanner.exercises.wger.WgerDtos.TranslationDto;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class ExerciseSyncServiceTest {

    private final ExerciseDescriptions descriptions = new ExerciseDescriptions();

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void storesCzechDataAndDropsExcludedAndStaleExercises() {
        NamedDto category = new NamedDto(11, "Chest");
        NamedDto dumbbell = new NamedDto(3, "Dumbbell");
        MuscleDto pecs = new MuscleDto(4, "Pectoralis major", "Chest", true);

        WgerClient wger = mock(WgerClient.class);
        when(wger.language()).thenReturn(2);
        when(wger.fetchMuscles()).thenReturn(List.of(pecs));
        when(wger.fetchEquipment()).thenReturn(List.of(dumbbell));
        when(wger.fetchCategories()).thenReturn(List.of(category));
        ExerciseDto bench = new ExerciseDto(73, category, List.of(pecs), List.of(), List.of(dumbbell), List.of(
                new TranslationDto("Bankdrücken", "<p>Hallo</p>", 1),
                new TranslationDto("Bench Press", "<p>Lie <b>down</b>.</p>", 2)));
        ExerciseDto custom = new ExerciseDto(2700, category, List.of(), List.of(), List.of(), List.of(
                new TranslationDto("Bench Press (Custom)", "", 2)));
        ExerciseDto germanOnly = new ExerciseDto(1, category, List.of(), List.of(), List.of(), List.of(
                new TranslationDto("Nur Deutsch", "", 1)));
        ExerciseDto newMove = new ExerciseDto(999_999, category, List.of(), List.of(), List.of(), List.of(
                new TranslationDto("New Move (Custom):", "<p>Lie <b>down</b>.</p><ul><li>Push</li></ul>", 2)));
        when(wger.fetchExercises()).thenReturn(List.of(bench, custom, germanOnly, newMove));

        ExerciseRepository exercises = mock(ExerciseRepository.class);
        MuscleRepository muscles = mock(MuscleRepository.class);
        EquipmentRepository equipment = mock(EquipmentRepository.class);
        ExerciseCategoryRepository categories = mock(ExerciseCategoryRepository.class);
        when(muscles.saveAll(ArgumentMatchers.<Iterable<Muscle>>any())).thenAnswer(inv -> toList(inv.getArgument(0)));
        when(equipment.saveAll(ArgumentMatchers.<Iterable<Equipment>>any())).thenAnswer(inv -> toList(inv.getArgument(0)));
        when(categories.saveAll(ArgumentMatchers.<Iterable<ExerciseCategory>>any()))
                .thenAnswer(inv -> toList(inv.getArgument(0)));
        Exercise stale = new Exercise();
        stale.setId(5);
        when(exercises.findAll()).thenReturn(List.of(stale));

        service(wger, exercises, muscles, equipment, categories).sync();

        ArgumentCaptor<Iterable> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(exercises).saveAll(saved.capture());
        List<Exercise> stored = toList(saved.getValue());
        assertEquals(2, stored.size());

        Exercise translated = stored.get(0);
        assertEquals(73, translated.getId());
        assertEquals("Bench press", translated.getName());
        assertEquals("Bench Press", translated.getNameEn());
        assertEquals(descriptions.resolve(73, null), translated.getDescription());
        assertTrue(translated.getDescription().startsWith("Lehněte si na lavici"));
        assertEquals("Prsa", translated.getCategory().getName());
        assertEquals("Prsní svaly", translated.getMuscles().iterator().next().getName());
        assertEquals("Jednoručky", translated.getEquipment().iterator().next().getName());
        assertTrue(translated.getMusclesSecondary().isEmpty());

        Exercise notTranslated = stored.get(1);
        assertEquals("New Move", notTranslated.getName());
        assertEquals("Lie down.\n• Push", notTranslated.getDescription());

        assertNotNull(translated.getCatalogVersion());
        assertEquals(16, translated.getCatalogVersion().length());
        assertEquals(translated.getCatalogVersion(), notTranslated.getCatalogVersion());
        verify(exercises).deleteAll(List.of(stale));
    }

    @Test
    void skipsSyncWhenCatalogIsCurrent() {
        WgerClient wger = mock(WgerClient.class);
        ExerciseRepository exercises = mock(ExerciseRepository.class);
        when(exercises.count()).thenReturn(5L);
        when(exercises.existsOutdated(anyString())).thenReturn(false);

        service(wger, exercises, mock(MuscleRepository.class), mock(EquipmentRepository.class),
                mock(ExerciseCategoryRepository.class)).syncIfNeeded();

        verify(wger, never()).fetchExercises();
    }

    @Test
    void syncsAgainWhenStoredRowsAreOutdated() {
        WgerClient wger = mock(WgerClient.class);
        ExerciseRepository exercises = mock(ExerciseRepository.class);
        when(exercises.count()).thenReturn(5L);
        when(exercises.existsOutdated(anyString())).thenReturn(true);

        service(wger, exercises, mock(MuscleRepository.class), mock(EquipmentRepository.class),
                mock(ExerciseCategoryRepository.class)).syncIfNeeded();

        verify(wger).fetchExercises();
    }

    private ExerciseSyncService service(WgerClient wger, ExerciseRepository exercises, MuscleRepository muscles,
                                        EquipmentRepository equipment, ExerciseCategoryRepository categories) {
        TransactionTemplate tx = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(null);
            }
        };
        return new ExerciseSyncService(wger, new ExerciseNames(), descriptions, exercises, muscles, equipment,
                categories, tx);
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> toList(Object iterable) {
        List<T> list = new ArrayList<>();
        ((Iterable<T>) iterable).forEach(list::add);
        return list;
    }
}
