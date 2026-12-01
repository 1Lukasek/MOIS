package cz.fitplanner.exercises.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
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
                new TranslationDto("Bench Press", "<p>Lie <b>down</b>.</p><ul><li>Push</li></ul>", 2)));
        ExerciseDto custom = new ExerciseDto(2700, category, List.of(), List.of(), List.of(), List.of(
                new TranslationDto("Bench Press (Custom)", "", 2)));
        ExerciseDto germanOnly = new ExerciseDto(1, category, List.of(), List.of(), List.of(), List.of(
                new TranslationDto("Nur Deutsch", "", 1)));
        when(wger.fetchExercises()).thenReturn(List.of(bench, custom, germanOnly));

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

        TransactionTemplate tx = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(null);
            }
        };
        new ExerciseSyncService(wger, new ExerciseNames(), exercises, muscles, equipment, categories, tx).sync();

        ArgumentCaptor<Iterable> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(exercises).saveAll(saved.capture());
        List<Exercise> stored = toList(saved.getValue());
        assertEquals(1, stored.size());
        Exercise e = stored.get(0);
        assertEquals(73, e.getId());
        assertEquals("Bench press", e.getName());
        assertEquals("Bench Press", e.getNameEn());
        assertEquals("Lie down.\n• Push", e.getDescription());
        assertEquals("Prsa", e.getCategory().getName());
        assertEquals("Prsní svaly", e.getMuscles().iterator().next().getName());
        assertEquals("Jednoručky", e.getEquipment().iterator().next().getName());
        verify(exercises).deleteAll(List.of(stale));
        assertTrue(e.getMusclesSecondary().isEmpty());
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> toList(Object iterable) {
        List<T> list = new ArrayList<>();
        ((Iterable<T>) iterable).forEach(list::add);
        return list;
    }
}
