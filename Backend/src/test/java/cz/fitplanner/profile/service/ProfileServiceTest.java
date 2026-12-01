package cz.fitplanner.profile.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import cz.fitplanner.auth.dto.AuthDtos.Account;
import cz.fitplanner.auth.service.AccountService;
import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.entity.Equipment;
import cz.fitplanner.exercises.repository.EquipmentRepository;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.profile.entity.UserProfile;
import cz.fitplanner.profile.repository.UserProfileRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ProfileServiceTest {

    private final UserProfileRepository profiles = mock(UserProfileRepository.class);
    private final EquipmentRepository equipment = mock(EquipmentRepository.class);
    private final AccountService accounts = mock(AccountService.class);
    private final ProfileService service = new ProfileService(profiles, equipment, accounts);

    @Test
    void goalsNeedGymOrAtLeastOneEquipment() {
        when(accounts.get(1L)).thenReturn(new Account(1L, "a@b.cz", "A", "B"));

        ApiException ex = assertThrows(ApiException.class, () -> service.updateGoals(1L,
                new Goals(Goal.FITNESS, ExperienceLevel.BEGINNER, 3, null, 45, Set.of(), false)));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("Vyberte alespoň jedno vybavení.", ex.getMessage());
    }

    @Test
    void gymAloneIsEnoughAndIsStored() {
        when(accounts.get(1L)).thenReturn(new Account(1L, "a@b.cz", "A", "B"));
        UserProfile profile = new UserProfile(1L);
        when(profiles.findById(1L)).thenReturn(Optional.of(profile));
        when(equipment.findAllById(Set.of())).thenReturn(List.of());

        ProfileResponse response = service.updateGoals(1L,
                new Goals(Goal.MUSCLE_GAIN, ExperienceLevel.ADVANCED, 5, null, 90, Set.of(), true));

        assertTrue(profile.isGymAccess());
        assertTrue(response.goals().gymAccess());
        assertTrue(response.goals().equipmentIds().isEmpty());
    }

    @Test
    void equipmentWithoutGymLeavesGymOff() {
        when(accounts.get(1L)).thenReturn(new Account(1L, "a@b.cz", "A", "B"));
        UserProfile profile = new UserProfile(1L);
        profile.setGymAccess(true);
        when(profiles.findById(1L)).thenReturn(Optional.of(profile));
        Equipment dumbbell = new Equipment();
        dumbbell.setId(3);
        dumbbell.setName("Jednoručky");
        when(equipment.findAllById(Set.of(3))).thenReturn(List.of(dumbbell));

        ProfileResponse response = service.updateGoals(1L,
                new Goals(Goal.FITNESS, ExperienceLevel.INTERMEDIATE, 3, null, 60, Set.of(3), false));

        assertFalse(profile.isGymAccess());
        assertFalse(response.goals().gymAccess());
        assertEquals(Set.of(3), response.goals().equipmentIds());
    }
}
