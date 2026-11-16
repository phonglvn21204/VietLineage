package com.company.project.common.service.mail.impl;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.repository.EmailVerificationOtpRepository;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.auth.service.MailQueueOutageGuard;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.repository.UserRepository;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Real application executor and transactions; only the SMTP connection is mocked. */
@SpringBootTest(properties = "spring.mail.username=no-reply@example.test")
@AutoConfigureMockMvc
@Timeout(20)
class AsyncMailIntegrationTest {
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AuthService authService;
    @Autowired
    private MailQueueOutageGuard mailQueueOutageGuard;
    @Autowired
    private MailService mailService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private EmailVerificationOtpRepository otpRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    @Qualifier("taskExecutor")
    private Executor executor;
    @MockBean
    private JavaMailSenderImpl mailSender;

    @BeforeEach
    void mockSmtp() {
        when(mailSender.createMimeMessage()).thenAnswer(invocation ->
                new MimeMessage(Session.getInstance(new Properties())));
    }

    @AfterEach
    void drainWorkerBeforeMockReset() {
        await().atMost(Duration.ofSeconds(5)).until(() ->
                ((ThreadPoolTaskExecutor) executor).getActiveCount() == 0
                        && ((ThreadPoolTaskExecutor) executor).getQueueSize() == 0);
    }

    @Test
    void registrationReturnsWhileSmtpIsBlocked_andWorkerSeesCommittedAccount() throws Exception {
        String email = uniqueEmail();
        CountDownLatch smtpEntered = new CountDownLatch(1);
        CountDownLatch releaseSmtp = new CountDownLatch(1);
        AtomicReference<Boolean> committed = new AtomicReference<>(false);
        AtomicReference<String> workerThread = new AtomicReference<>();
        doAnswer(invocation -> {
            workerThread.set(Thread.currentThread().getName());
            committed.set(userRepository.findByEmail(email)
                    .map(user -> !otpRepository.findByUserId(user.getId()).isEmpty()).orElse(false));
            smtpEntered.countDown();
            if (!releaseSmtp.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("test SMTP latch timed out");
            }
            return null;
        }).when(mailSender).send(any(MimeMessage.class));

        ExecutorService requests = Executors.newSingleThreadExecutor();
        try {
            Future<Integer> response = requests.submit(() -> registerHttp(email));
            assertThat(smtpEntered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(response.get(2, TimeUnit.SECONDS)).isEqualTo(201);
            assertThat(releaseSmtp.getCount()).isEqualTo(1);
            assertThat(committed.get()).isTrue();
            assertThat(workerThread.get()).startsWith("async-");
        } finally {
            releaseSmtp.countDown();
            requests.shutdownNow();
        }
    }

    @Test
    void smtpFailure_keepsUnverifiedAccountAndOtp() throws Exception {
        String email = uniqueEmail();
        doThrow(new MailSendException("simulated SMTP failure"))
                .when(mailSender).send(any(MimeMessage.class));
        assertThat(registerHttp(email)).isEqualTo(201);
        drainWorkerBeforeMockReset();
        verify(mailSender).send(any(MimeMessage.class));
        var user = userRepository.findByEmail(email).orElseThrow();
        assertThat(user.isEmailVerified()).isFalse();
        assertThat(otpRepository.findByUserId(user.getId())).hasSize(1)
                .allSatisfy(otp -> assertThat(otp.getUsedAt()).isNull());
    }

    @Test
    void outerTransactionRollback_cancelsRegistrationMail() {
        String email = uniqueEmail();
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            CreateUserRequest request = new CreateUserRequest();
            request.setEmail(email);
            request.setPassword("Password1");
            request.setFullName("Async Test");
            authService.register(request);
            verifyNoInteractions(mailSender);
            status.setRollbackOnly();
        });
        drainWorkerBeforeMockReset();
        verifyNoInteractions(mailSender);
        assertThat(userRepository.findByEmail(email)).isEmpty();
    }

    @Test
    void passwordResetMail_waitsForCommit() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            mailService.sendPasswordResetOtp("async@example.test", "123456");
            verifyNoInteractions(mailSender);
        });
        drainWorkerBeforeMockReset();
        verify(mailSender).send(any(MimeMessage.class));
    }

    @Test
    void fullQueue_returns503AndRollsBackRegistration() throws Exception {
        String email = uniqueEmail();
        CountDownLatch release = new CountDownLatch(1);
        drainWorkerBeforeMockReset();
        ThreadPoolExecutor pool = ((ThreadPoolTaskExecutor) executor).getThreadPoolExecutor();
        pool.prestartAllCoreThreads();
        int existingWorkers = pool.getPoolSize();
        CountDownLatch existingWorkersStarted = new CountDownLatch(existingWorkers);
        CountDownLatch allWorkersStarted = new CountDownLatch(pool.getMaximumPoolSize());
        Runnable occupyWorker = () -> {
            existingWorkersStarted.countDown();
            allWorkersStarted.countDown();
            try {
                release.await(15, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        try {
            // Occupy the existing workers before filling the queue: idle workers need not dequeue immediately.
            for (int i = 0; i < existingWorkers; i++) {
                executor.execute(occupyWorker);
            }
            assertThat(existingWorkersStarted.await(5, TimeUnit.SECONDS)).isTrue();
            int queueCapacity = pool.getQueue().remainingCapacity();
            for (int i = 0; i < queueCapacity; i++) {
                executor.execute(occupyWorker);
            }
            // A full queue makes these tasks start the remaining non-core workers.
            for (int i = existingWorkers; i < pool.getMaximumPoolSize(); i++) {
                executor.execute(occupyWorker);
            }
            assertThat(allWorkersStarted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(pool.getActiveCount()).isEqualTo(pool.getMaximumPoolSize());
            assertThat(pool.getQueue().remainingCapacity()).isZero();
            assertThat(registerHttp(email)).isEqualTo(503);
            assertThat(userRepository.findByEmail(email)).isEmpty();
            verifyNoInteractions(mailSender);
        } finally {
            release.countDown();
            mailQueueOutageGuard.markUp();
        }
    }

    private int registerHttp(String email) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email
                                + "\",\"password\":\"Password1\",\"fullName\":\"Async Test\"}"))
                .andReturn().getResponse().getStatus();
    }

    private String uniqueEmail() {
        return "async-" + UUID.randomUUID() + "@example.test";
    }
}
