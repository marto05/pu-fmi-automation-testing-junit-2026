package pu.fmi.modelrent.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import pu.fmi.modelrent.exception.ModelRentException;
import pu.fmi.modelrent.model.Client;
import pu.fmi.modelrent.model.Job;
import pu.fmi.modelrent.model.enums.JobStatus;
import pu.fmi.modelrent.model.enums.Role;
import pu.fmi.modelrent.repository.ModelRepository;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class JobServiceTest {

    private JobService jobService;
    private ModelRepository modelRepository;
    private PriceCalculator priceCalculator;

    @BeforeEach
    void setUp(){
        modelRepository = new ModelRepository();
        priceCalculator = new PriceCalculator();

        jobService = new JobService(modelRepository, priceCalculator);
    }

    @Test
    void testThatStudentCanCreateJobWith_10_000_tokens(){

        Client client = new Client(
                "Tsvetan Ivanov",
                Role.STUDENT
        );

       Job job = jobService.submitJob(client,
                "maritsa-small-1",
                10_000
       );

       BigDecimal expectedPrice = new BigDecimal("0.50");

       assertEquals(JobStatus.QUEUED, job.getStatus());
       assertEquals(10_000, job.getTokens());
       assertEquals("maritsa-small-1", job.getModel().getName());
       assertEquals(Role.STUDENT, job.getClient().getRole());

       assertEquals(0, expectedPrice.compareTo(job.getPrice()));
    }

    @Test
    void testThatStudentCannotUseLargeModel(){

        Client client = new Client(
                "Tsvetan Ivanov",
                Role.STUDENT);

        Executable task = () -> jobService.submitJob(client,
                "rodopi-large-1",
                10_000);

        ModelRentException exception = assertThrowsExactly(
                ModelRentException.class,
                task
        );

        assertEquals(
                "Role does not allow this model",
                exception.getMessage()
        );
    }

    @Test
    @DisplayName("Надвишена месечна квота")
    void rejectsJobThatWouldExceedStudentMonthlyQuota() {
        Client student = new Client("Student", Role.STUDENT);
        student.addUsedTokens(150_000);

        ModelRentException exception = assertThrowsExactly(
                ModelRentException.class,
                () -> jobService.submitJob(student, "maritsa-small-1", 60_000)
        );

        assertEquals("Monthly quota exceeded", exception.getMessage());
    }

    @Test
    @DisplayName("Моделът е зает")
    void rejectsStartingSecondJobOnBusyModel() {
        Client client = new Client("Partner", Role.PARTNER);
        String modelName = "maritsa-small-1";
        Job firstJob = jobService.submitJob(client, modelName, 1_000);
        Job secondJob = jobService.submitJob(client, modelName, 2_000);
        jobService.startJob(firstJob.getId());

        ModelRentException exception = assertThrowsExactly(
                ModelRentException.class,
                () -> jobService.startJob(secondJob.getId())
        );

        assertEquals("Model is busy", exception.getMessage());
    }
}
