package pu.fmi.modelrent.homework.hw2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pu.fmi.modelrent.exception.ModelRentException;
import pu.fmi.modelrent.external.BillingService;
import pu.fmi.modelrent.external.NotificationService;
import pu.fmi.modelrent.external.PaymentDeclinedException;
import pu.fmi.modelrent.model.Client;
import pu.fmi.modelrent.model.Job;
import pu.fmi.modelrent.model.enums.JobStatus;
import pu.fmi.modelrent.model.enums.Role;
import pu.fmi.modelrent.repository.ModelRepository;
import pu.fmi.modelrent.service.JobService;
import pu.fmi.modelrent.service.PriceCalculator;

/**
 * Домашна работа 2: Поддръжката на ModelRent.
 *
 * <p>Всички тестове от домашното се пишат в този клас. Полетата, анотациите, {@code @BeforeEach} и
 * помощните методи ги добавяте вие. Пример за тест към тикет: {@link TicketExampleTest}.
 */
@ExtendWith(MockitoExtension.class)
class JobServiceTicketsTest {

  private static final String SMALL_MODEL = "maritsa-small-1";
  private static final long PAID_JOB_TOKENS = 10_000;

  @Mock private NotificationService notificationService;
  @Mock private BillingService billingService;

  private JobService jobService;

  @BeforeEach
  void setUp() {
    jobService =
        new JobService(
            new ModelRepository(), new PriceCalculator(), notificationService, billingService);
  }

  // ==================== Част 1. Тестът, на който никой не вярва ====================

  // При две стартирания 6 и 5 от 50 опита завършиха с ModelRentException („Payment declined“).
  // Симулираната банка чака 1,5 s и отказва на случаен принцип при около 1 от 10 плащания.
  // При успех SMTP добавя 2 s, затова измереното време беше около 3,66 s при успех и 1,63 s при отказ.
  @Test
  void completesPaidJobAndNotifiesClient() {
    Client ana = new Client("Ана", Role.STUDENT);
    Job job = startJob(ana, PAID_JOB_TOKENS);

    jobService.completeJob(job.getId());

    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(job.getModel().isBusy()).isFalse();
    assertThat(ana.getUsedTokensThisMonth()).isEqualTo(PAID_JOB_TOKENS);

    InOrder calls = inOrder(billingService, notificationService);
    calls.verify(billingService).charge(ana, job.getPrice());
    calls.verify(notificationService).send(ana, "Job #1 completed");
    verifyNoMoreInteractions(billingService, notificationService);
  }

  // ==================== Част 2. Пощенската кутия: основателно или не? ====================

  // Тикет #101: ОСНОВАТЕЛНО - отказът на банката оставя задачата RUNNING и модела зает.
  @Test
  void leavesJobRunningWhenPaymentIsDeclined() {
    Client ana = spy(new Client("Ана", Role.STUDENT));
    Job job = startJob(ana, PAID_JOB_TOKENS);
    doThrow(new PaymentDeclinedException("Card declined"))
        .when(billingService).charge(ana, job.getPrice());

    assertThatThrownBy(() -> jobService.completeJob(job.getId()))
        .isExactlyInstanceOf(ModelRentException.class)
        .hasMessage("Payment declined");

    assertThat(job.getStatus()).isEqualTo(JobStatus.RUNNING);
    assertThat(job.getModel().isBusy()).isTrue();
    assertThat(ana.getUsedTokensThisMonth()).isZero();
    verify(billingService).charge(ana, job.getPrice());
    verify(ana, never()).addUsedTokens(anyLong());
    verifyNoInteractions(notificationService);
  }

  // Тикет #102: НЕОСНОВАТЕЛНО - задачата струва 0.00 и за нея няма опит за плащане.
  @Test
  void completesZeroPriceJobWithoutAttemptingPayment() {
    Client maria = new Client("Мария", Role.PHD);
    Job job = startJob(maria, 1);
    assertThat(job.getPrice()).isEqualByComparingTo("0.00");

    jobService.completeJob(job.getId());

    verify(billingService, never()).charge(any(), any());
    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    verify(notificationService).send(maria, "Job #1 completed");
  }

  // Тикет #103: НЕОСНОВАТЕЛНО - при неуспешен имейл платената задача остава приключена.
  @Test
  void keepsJobCompletedWhenNotificationFails() {
    Client georgi = new Client("Георги", Role.PARTNER);
    Job job = startJob(georgi, PAID_JOB_TOKENS);
    doThrow(new RuntimeException("SMTP unavailable"))
        .when(notificationService).send(georgi, "Job #1 completed");

    assertThatCode(() -> jobService.completeJob(job.getId())).doesNotThrowAnyException();

    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(job.getModel().isBusy()).isFalse();
    assertThat(georgi.getUsedTokensThisMonth()).isEqualTo(PAID_JOB_TOKENS);
    assertThat(job.getPrice()).isEqualByComparingTo("1.00");
    verify(billingService).charge(georgi, job.getPrice());
    verify(notificationService).send(georgi, "Job #1 completed");
  }

  // Тикет #104: НЕОСНОВАТЕЛНО - само вторият опит е успешен и токените се записват веднъж.
  @Test
  void completesJobOnceAfterRetryingDeclinedPayment() {
    Client ana = spy(new Client("Ана", Role.STUDENT));
    Job job = startJob(ana, PAID_JOB_TOKENS);
    doThrow(new PaymentDeclinedException("Card declined")).doNothing()
        .when(billingService).charge(ana, job.getPrice());

    assertThatThrownBy(() -> jobService.completeJob(job.getId()))
        .isExactlyInstanceOf(ModelRentException.class)
        .hasMessage("Payment declined");
    assertThat(job.getStatus()).isEqualTo(JobStatus.RUNNING);
    assertThat(job.getModel().isBusy()).isTrue();
    assertThat(ana.getUsedTokensThisMonth()).isZero();
    verify(billingService).charge(ana, job.getPrice());
    verify(ana, never()).addUsedTokens(anyLong());
    verifyNoInteractions(notificationService);

    jobService.completeJob(job.getId());

    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(job.getModel().isBusy()).isFalse();
    assertThat(ana.getUsedTokensThisMonth()).isEqualTo(PAID_JOB_TOKENS);
    verify(billingService, times(2)).charge(ana, job.getPrice());
    verify(ana).addUsedTokens(PAID_JOB_TOKENS);
    verify(notificationService).send(ana, "Job #1 completed");
    verifyNoMoreInteractions(billingService, notificationService);
  }

  // Тикет #105: ОСНОВАТЕЛНО - безплатната задача добавя 1 токен към месечното потребление.
  @Test
  void countsTokensFromZeroPriceJobTowardQuota() {
    Client maria = new Client("Мария", Role.PHD);
    Job job = startJob(maria, 1);
    assertThat(job.getPrice()).isEqualByComparingTo("0.00");
    assertThat(maria.getUsedTokensThisMonth()).isZero();

    jobService.completeJob(job.getId());

    assertThat(maria.getUsedTokensThisMonth()).isEqualTo(1);
  }

  private Job startJob(Client client, long tokens) {
    Job job = jobService.submitJob(client, SMALL_MODEL, tokens);
    return jobService.startJob(job.getId());
  }
}
