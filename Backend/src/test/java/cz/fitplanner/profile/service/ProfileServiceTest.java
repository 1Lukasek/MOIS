package cz.fitplanner.profile.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.auth.dto.AuthDtos.Account;
import cz.fitplanner.auth.service.AccountService;
import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.entity.Equipment;
import cz.fitplanner.exercises.repository.EquipmentRepository;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.dto.ProfileDtos.Personal;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Gender;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.profile.entity.UserProfile;
import cz.fitplanner.profile.repository.UserProfileRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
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
    void personalDetailsUpdateAccountAndNutritionProfile() {
        Personal input = new Personal("Jana", "Nová", "jana@example.cz",
                LocalDate.of(1995, 6, 12), Gender.OTHER, 172, new BigDecimal("68.5"));
        Account account = new Account(1L, input.email(), input.firstName(), input.lastName());
        UserProfile profile = new UserProfile(1L);
        when(accounts.updateIdentity(1L, input.firstName(), input.lastName(), input.email())).thenReturn(account);
        when(profiles.findById(1L)).thenReturn(Optional.of(profile));

        ProfileResponse response = service.updatePersonal(1L, input);

        verify(accounts).updateIdentity(1L, input.firstName(), input.lastName(), input.email());
        assertEquals(input, response.personal());
        assertEquals(input.birthDate(), profile.getBirthDate());
        assertEquals(input.gender(), profile.getGender());
        assertEquals(input.heightCm(), profile.getHeightCm());
        assertEquals(input.weightKg(), profile.getWeightKg());
    }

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
