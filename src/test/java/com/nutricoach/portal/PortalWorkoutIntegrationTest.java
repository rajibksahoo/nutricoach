package com.nutricoach.portal;

import tools.jackson.databind.ObjectMapper;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.library.dto.CompleteWorkoutRequest;
import com.nutricoach.library.entity.*;
import com.nutricoach.library.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PortalWorkoutIntegrationTest extends AbstractIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired ExerciseRepository exerciseRepository;
    @Autowired WorkoutRepository workoutRepository;
    @Autowired WorkoutSectionRepository workoutSectionRepository;
    @Autowired WorkoutSectionAssignmentRepository sectionAssignmentRepository;
    @Autowired WorkoutSectionExerciseRepository sectionExerciseRepository;
    @Autowired ProgramRepository programRepository;
    @Autowired ProgramDayRepository programDayRepository;
    @Autowired ClientProgramAssignmentRepository assignmentRepository;
    @Autowired ClientWorkoutCompletionRepository completionRepository;
    @Autowired ClientWorkoutScheduleRepository scheduleRepository;
    @Autowired ClientWorkoutAssignmentRepository workoutAssignmentRepository;
    @Autowired JwtService jwtService;
    @Autowired ObjectMapper objectMapper;

    private Coach coach;
    private Client client;
    private Program program;
    private Workout workout;
    private String clientJwt;

    @BeforeEach
    void setup() {
        coachRepository.findByPhone("9700050001").ifPresent(existing -> {
            // Children before parents: completions reference workouts/clients.
            completionRepository.deleteAll(completionRepository.findAll().stream()
                    .filter(c -> c.getCoachId().equals(existing.getId())).toList());
            workoutAssignmentRepository.deleteAll(workoutAssignmentRepository.findAll().stream()
                    .filter(a -> a.getCoachId().equals(existing.getId())).toList());
            scheduleRepository.deleteAll(scheduleRepository.findAll().stream()
                    .filter(sc -> sc.getCoachId().equals(existing.getId())).toList());
            assignmentRepository.deleteAll(assignmentRepository.findAll().stream()
                    .filter(a -> a.getCoachId().equals(existing.getId())).toList());
            programRepository.findAll().stream().filter(p -> p.getCoachId().equals(existing.getId()))
                    .forEach(p -> {
                        programDayRepository.deleteAll(programDayRepository.findByProgramIdOrderByDayNumberAsc(p.getId()));
                        programRepository.delete(p);
                    });
            workoutRepository.findAll().stream().filter(w -> w.getCoachId().equals(existing.getId()))
                    .forEach(w -> {
                        sectionAssignmentRepository.deleteAll(sectionAssignmentRepository.findByWorkoutIdOrderByPositionAsc(w.getId()));
                        workoutRepository.delete(w);
                    });
            workoutSectionRepository.findAll().stream().filter(s -> s.getCoachId().equals(existing.getId()))
                    .forEach(s -> {
                        sectionExerciseRepository.deleteAll(sectionExerciseRepository.findBySectionIdOrderByPositionAsc(s.getId()));
                        workoutSectionRepository.delete(s);
                    });
            exerciseRepository.findAll().stream().filter(e -> existing.getId().equals(e.getCoachId()))
                    .forEach(exerciseRepository::delete);
            clientRepository.findAllByCoachId(existing.getId()).forEach(clientRepository::delete);
            coachRepository.delete(existing);
        });

        coach = coachRepository.save(Coach.builder()
                .phone("9700050001").name("Portal Workout Coach")
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L)).build());
        client = clientRepository.save(Client.builder()
                .coachId(coach.getId()).phone("9700050002").name("Portal Workout Client")
                .status(Client.Status.ACTIVE).build());
        clientJwt = jwtService.generateClientToken(client.getPhone(), client.getId(), coach.getId());

        // Workout: one section with one exercise (3x10).
        Exercise exercise = exerciseRepository.save(Exercise.builder()
                .coachId(coach.getId()).name("Barbell Squat").category(Exercise.Category.strength).build());
        workout = workoutRepository.save(Workout.builder()
                .coachId(coach.getId()).name("Leg Day").build());
        WorkoutSection section = workoutSectionRepository.save(WorkoutSection.builder()
                .coachId(coach.getId()).name("Main").sectionType(WorkoutSection.Type.MAIN).build());
        sectionAssignmentRepository.save(WorkoutSectionAssignment.builder()
                .workoutId(workout.getId()).sectionId(section.getId()).position(0).build());
        sectionExerciseRepository.save(WorkoutSectionExercise.builder()
                .sectionId(section.getId()).exerciseId(exercise.getId()).position(0)
                .sets(3).reps(10).weight("100kg").build());

        // 4-week program; day 1 -> the workout.
        program = programRepository.save(Program.builder()
                .coachId(coach.getId()).name("Strength Base").weeks(4).durationDays(28).build());
        programDayRepository.save(ProgramDay.builder()
                .programId(program.getId()).dayNumber(1).workoutId(workout.getId()).build());
    }

    @Test
    void upcomingWorkouts_startToday_returnsDatedWorkoutWithExercises() throws Exception {
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now()).build());

        mockMvc.perform(get("/api/v1/portal/workouts").header("Authorization", "Bearer " + clientJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].workoutName").value("Leg Day"))
                .andExpect(jsonPath("$.data[0].programName").value("Strength Base"))
                .andExpect(jsonPath("$.data[0].date").value(LocalDate.now().toString()))
                .andExpect(jsonPath("$.data[0].exerciseCount").value(1))
                .andExpect(jsonPath("$.data[0].exercises[0].name").value("Barbell Squat"))
                .andExpect(jsonPath("$.data[0].exercises[0].sets").value(3))
                .andExpect(jsonPath("$.data[0].exercises[0].target").value("100kg x 10"));
    }

    @Test
    void upcomingWorkouts_startInPast_excludesElapsedDays() throws Exception {
        // Day 1 started 3 days ago -> in the past, should be excluded.
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now().minusDays(3)).build());

        mockMvc.perform(get("/api/v1/portal/workouts").header("Authorization", "Bearer " + clientJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    private void schedule(LocalDate date, String notes) {
        scheduleRepository.save(ClientWorkoutSchedule.builder()
                .coachId(coach.getId()).clientId(client.getId()).workoutId(workout.getId())
                .scheduledDate(date).notes(notes).build());
    }

    @Test
    void upcomingWorkouts_includesOneOffScheduledWorkouts_andClientCanCompleteThem() throws Exception {
        schedule(LocalDate.now().minusDays(1), "yesterday");
        schedule(LocalDate.now(), "Go light on the knee");

        mockMvc.perform(get("/api/v1/portal/workouts").header("Authorization", "Bearer " + clientJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].workoutName").value("Leg Day"))
                .andExpect(jsonPath("$.data[0].notes").value("Go light on the knee"))
                .andExpect(jsonPath("$.data[0].programName").doesNotExist())
                .andExpect(jsonPath("$.data[0].exercises[0].name").value("Barbell Squat"))
                .andExpect(jsonPath("$.data[0].completed").value(false));

        mockMvc.perform(post("/api/v1/portal/workouts/complete").header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(workout.getId(), LocalDate.now())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.completed").value(true));
    }

    @Test
    void upcomingWorkouts_sameWorkoutFromProgramAndSchedule_isListedOnce() throws Exception {
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now()).build());
        schedule(LocalDate.now(), null);

        mockMvc.perform(get("/api/v1/portal/workouts").header("Authorization", "Bearer " + clientJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].programName").value("Strength Base"));
    }

    // ── Anytime workouts (assigned without a date) ───────────────────────────

    private ClientWorkoutAssignment assignAnytime(String notes) {
        return workoutAssignmentRepository.save(ClientWorkoutAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).workoutId(workout.getId())
                .assignedAt(Instant.now().minusSeconds(30 * 24 * 3600L)).notes(notes).build());
    }

    @Test
    void anytimeWorkouts_areListedForToday_andCanBeCompleted() throws Exception {
        assignAnytime("Twice a week is plenty");

        mockMvc.perform(get("/api/v1/portal/workouts/anytime").header("Authorization", "Bearer " + clientJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].workoutName").value("Leg Day"))
                .andExpect(jsonPath("$.data[0].date").value(LocalDate.now().toString()))
                .andExpect(jsonPath("$.data[0].notes").value("Twice a week is plenty"))
                .andExpect(jsonPath("$.data[0].exercises[0].name").value("Barbell Squat"))
                .andExpect(jsonPath("$.data[0].completed").value(false));
        // The dated list is unchanged.
        mockMvc.perform(get("/api/v1/portal/workouts").header("Authorization", "Bearer " + clientJwt))
                .andExpect(jsonPath("$.data.length()").value(0));

        mockMvc.perform(post("/api/v1/portal/workouts/complete").header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(workout.getId(), LocalDate.now())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.completed").value(true));
        mockMvc.perform(get("/api/v1/portal/workouts/anytime").header("Authorization", "Bearer " + clientJwt))
                .andExpect(jsonPath("$.data[0].completed").value(true));
    }

    @Test
    void anytimeWorkouts_doneYesterday_areOpenAgainToday() throws Exception {
        assignAnytime(null);
        completionRepository.save(ClientWorkoutCompletion.builder()
                .coachId(coach.getId()).clientId(client.getId()).workoutId(workout.getId())
                .workoutDate(LocalDate.now().minusDays(1)).completedAt(Instant.now()).build());

        mockMvc.perform(get("/api/v1/portal/workouts/anytime").header("Authorization", "Bearer " + clientJwt))
                .andExpect(jsonPath("$.data[0].completed").value(false));
    }

    @Test
    void anytimeWorkouts_skipOnesUnassignedOrAlreadyOnTodaysSchedule() throws Exception {
        ClientWorkoutAssignment assigned = assignAnytime(null);
        schedule(LocalDate.now(), null);
        mockMvc.perform(get("/api/v1/portal/workouts/anytime").header("Authorization", "Bearer " + clientJwt))
                .andExpect(jsonPath("$.data.length()").value(0));

        scheduleRepository.deleteAll(scheduleRepository.findAll().stream()
                .filter(s -> s.getCoachId().equals(coach.getId())).toList());
        assigned.setDeletedAt(Instant.now());
        workoutAssignmentRepository.save(assigned);
        mockMvc.perform(get("/api/v1/portal/workouts/anytime").header("Authorization", "Bearer " + clientJwt))
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(post("/api/v1/portal/workouts/complete").header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(workout.getId(), LocalDate.now())))
                .andExpect(status().isNotFound());
    }

    @Test
    void anytimeWorkouts_areInvisibleToAnotherClient() throws Exception {
        assignAnytime(null);
        Client other = clientRepository.save(Client.builder()
                .coachId(coach.getId()).phone("9700050004").name("Other Client")
                .status(Client.Status.ACTIVE).build());
        String otherJwt = jwtService.generateClientToken(other.getPhone(), other.getId(), coach.getId());

        mockMvc.perform(get("/api/v1/portal/workouts/anytime").header("Authorization", "Bearer " + otherJwt))
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(post("/api/v1/portal/workouts/complete").header("Authorization", "Bearer " + otherJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(workout.getId(), LocalDate.now())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/workouts/anytime")).andExpect(status().isUnauthorized());
    }

    @Test
    void upcomingWorkouts_noAssignment_returnsEmpty() throws Exception {
        mockMvc.perform(get("/api/v1/portal/workouts").header("Authorization", "Bearer " + clientJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void upcomingWorkouts_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/portal/workouts"))
                .andExpect(status().isUnauthorized());
    }

    private String completeBody(UUID workoutId, LocalDate date) throws Exception {
        return objectMapper.writeValueAsString(new CompleteWorkoutRequest(workoutId, date, null, null, null));
    }

    @Test
    void complete_scheduledWorkoutToday_returns201WithCompletedTrue() throws Exception {
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now()).build());

        mockMvc.perform(post("/api/v1/portal/workouts/complete")
                        .header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(workout.getId(), LocalDate.now())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.workoutName").value("Leg Day"))
                .andExpect(jsonPath("$.data.completed").value(true));
    }

    @Test
    void complete_thenList_showsCompletedTrueForThatDateOnly() throws Exception {
        // 4-week program with day 1 and day 8 mapped to the same workout.
        programDayRepository.save(ProgramDay.builder()
                .programId(program.getId()).dayNumber(8).workoutId(workout.getId()).build());
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now()).build());

        mockMvc.perform(post("/api/v1/portal/workouts/complete")
                        .header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(workout.getId(), LocalDate.now())))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/portal/workouts").header("Authorization", "Bearer " + clientJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].date").value(LocalDate.now().toString()))
                .andExpect(jsonPath("$.data[0].completed").value(true))
                .andExpect(jsonPath("$.data[1].date").value(LocalDate.now().plusDays(7).toString()))
                .andExpect(jsonPath("$.data[1].completed").value(false));
    }

    @Test
    void complete_twice_isIdempotent_noDuplicateRow() throws Exception {
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now()).build());
        String body = completeBody(workout.getId(), LocalDate.now());

        mockMvc.perform(post("/api/v1/portal/workouts/complete")
                        .header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/portal/workouts/complete")
                        .header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.completed").value(true));

        long rows = completionRepository.findByCoachIdAndClientIdAndDeletedAtIsNull(
                coach.getId(), client.getId()).size();
        org.junit.jupiter.api.Assertions.assertEquals(1, rows);
    }

    @Test
    void complete_unknownWorkoutId_returns404() throws Exception {
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now()).build());

        mockMvc.perform(post("/api/v1/portal/workouts/complete")
                        .header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(UUID.randomUUID(), LocalDate.now())))
                .andExpect(status().isNotFound());
    }

    @Test
    void complete_wrongDateForWorkout_returns404() throws Exception {
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now()).build());

        // Day 1 workout is scheduled today, not tomorrow.
        mockMvc.perform(post("/api/v1/portal/workouts/complete")
                        .header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(workout.getId(), LocalDate.now().plusDays(1))))
                .andExpect(status().isNotFound());
    }

    @Test
    void complete_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/portal/workouts/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(workout.getId(), LocalDate.now())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void complete_byClientA_doesNotAffectClientBList() throws Exception {
        // Client A completes today's workout.
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(client.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now()).build());
        mockMvc.perform(post("/api/v1/portal/workouts/complete")
                        .header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody(workout.getId(), LocalDate.now())))
                .andExpect(status().isCreated());

        // Client B, same coach + same program assignment, sees completed=false.
        Client clientB = clientRepository.save(Client.builder()
                .coachId(coach.getId()).phone("9700050003").name("Portal Workout Client B")
                .status(Client.Status.ACTIVE).build());
        String clientBJwt = jwtService.generateClientToken(clientB.getPhone(), clientB.getId(), coach.getId());
        assignmentRepository.save(ClientProgramAssignment.builder()
                .coachId(coach.getId()).clientId(clientB.getId()).programId(program.getId())
                .assignedAt(Instant.now()).startDate(LocalDate.now()).build());

        mockMvc.perform(get("/api/v1/portal/workouts").header("Authorization", "Bearer " + clientBJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].completed").value(false));
    }
}
