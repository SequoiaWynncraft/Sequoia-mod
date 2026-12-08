package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.network.TreasuryOutErrorMessage;
import com.seqwawa.seq.network.TreasuryOutRecordedMessage;
import com.seqwawa.seq.network.TreasuryOutRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class TreasuryOutManagerTest {

    @Test
    void rejectsAnotherMinecraftAccountWithoutCreatingOrSendingARequest() {
        TestContext context = contextWithIds("unused");

        boolean submitted = context.manager.submit(
                "SomeoneElse", true, "2stx", "Solo", "season payout", notice -> context.feedback.add(notice.text()));

        assertFalse(submitted);
        assertEquals(0, context.sent.size());
        assertEquals(0, context.idCalls.get());
        assertTrue(context.feedback.getLast().contains("playing as cinfrascitizen"));
    }

    @Test
    void rejectsDisconnectedWebsocket() {
        TestContext context = contextWithIds("unused");

        boolean submitted = context.manager.submit(
                "cinfrascitizen", false, "2stx", "Solo", "season payout", notice -> context.feedback.add(notice.text()));

        assertFalse(submitted);
        assertEquals(0, context.sent.size());
        assertEquals(0, context.idCalls.get());
        assertTrue(context.feedback.getLast().contains("verified cinfrascitizen Minecraft session"));
    }

    @Test
    void allowsConnectedSocketWithoutAnAuthenticatedOperatorSession() {
        TestContext context = contextWithIds("request-1");

        boolean submitted = context.manager.submit(
                "cinfrascitizen", true, "2stx", "Solo", "season payout", notice -> context.feedback.add(notice.text()));

        assertTrue(submitted);
        assertEquals(1, context.sent.size());
        assertEquals("request-1", context.sent.getFirst().requestId());
    }

    @Test
    void rejectsBlankFieldsBeforeGeneratingARequestId() {
        TestContext context = contextWithIds("unused");

        boolean submitted = context.manager.submit(
                "cinfrascitizen", true, "2stx", "Solo", "  ", notice -> context.feedback.add(notice.text()));

        assertFalse(submitted);
        assertEquals(0, context.idCalls.get());
        assertEquals(0, context.sent.size());
        assertTrue(context.feedback.getLast().contains("all required"));
    }

    @Test
    void confirmationIncludesEverySensitiveFieldBeforeSend() {
        AtomicReference<String> feedbackAtSend = new AtomicReference<>();
        List<String> feedback = new ArrayList<>();
        FakeTimeoutScheduler scheduler = new FakeTimeoutScheduler();
        TreasuryOutManager manager = new TreasuryOutManager(
                () -> "request-1",
                request -> {
                    feedbackAtSend.set(feedback.getLast());
                    return true;
                },
                scheduler);

        assertTrue(manager.submit(
                "cinfrascitizen",
                true,
                "32le",
                "cinfrascitizen",
                "guild event prizes",
                notice -> feedback.add(notice.text())));
        assertEquals(
                "Submitting Treasury OUT: 32le — cinfrascitizen — guild event prizes", feedbackAtSend.get());
    }

    @Test
    void preservesAmountExpressionForBackendNormalization() {
        TestContext context = contextWithIds("request-1");

        assertTrue(context.manager.submit(
                "cinfrascitizen",
                true,
                " 2stx5le+1stx5le+4stx4le ",
                "Solo",
                "season payout",
                notice -> context.feedback.add(notice.text())));

        assertEquals("2stx5le+1stx5le+4stx4le", context.sent.getFirst().amount());
        assertEquals(1, context.sent.size());
    }

    @Test
    void correlatesRecordedResponseByRequestId() {
        TestContext context = contextWithIds("request-1", "request-2");
        assertTrue(submit(context, "first reason"));
        assertTrue(submit(context, "second reason"));

        assertFalse(context.manager.handleRecorded(new TreasuryOutRecordedMessage(
                "treasury_out_recorded", "unknown", "Season 32", 7, "462LE", "Solo", "ignored", "2026-08-01")));
        assertEquals(2, context.manager.pendingCount());

        assertTrue(context.manager.handleRecorded(new TreasuryOutRecordedMessage(
                "treasury_out_recorded",
                "request-2",
                "Season 32",
                7,
                "462LE",
                "Solo",
                "second reason",
                "2026-08-01")));
        assertTrue(context.manager.isPending("request-1"));
        assertFalse(context.manager.isPending("request-2"));
        assertEquals("Treasury OUT recorded: 462LE — Season 32, row 7 (2026-08-01)", context.feedback.getLast());
    }

    @ParameterizedTest
    @MethodSource("backendErrors")
    void mapsAndCompletesRelevantBackendErrors(String code, String message, String expectedText) {
        TestContext context = contextWithIds("request-1");
        assertTrue(submit(context, "season payout"));

        assertTrue(context.manager.handleError(new TreasuryOutErrorMessage("request-1", code, message)));

        assertFalse(context.manager.isPending("request-1"));
        assertTrue(context.feedback.getLast().contains(expectedText));
        assertTrue(context.scheduler.cancelled);
    }

    @Test
    void timeoutReportsUncertainResultWithoutRetryingOrGeneratingANewRequestId() {
        TestContext context = contextWithIds("request-1", "must-not-be-used");
        assertTrue(submit(context, "season payout"));

        context.scheduler.runTimeout();

        assertFalse(context.manager.isPending("request-1"));
        assertEquals(1, context.sent.size());
        assertEquals("request-1", context.sent.getFirst().requestId());
        assertEquals(1, context.idCalls.get());
        assertTrue(context.feedback.getLast().contains("result is uncertain"));
    }

    @Test
    void failedTransportRemovesPendingRequest() {
        FakeTimeoutScheduler scheduler = new FakeTimeoutScheduler();
        TreasuryOutManager manager = new TreasuryOutManager(() -> "request-1", request -> false, scheduler);
        List<String> feedback = new ArrayList<>();

        assertFalse(manager.submit(
                "cinfrascitizen",
                true,
                "2stx",
                "Solo",
                "season payout",
                notice -> feedback.add(notice.text())));
        assertEquals(0, manager.pendingCount());
        assertTrue(feedback.getLast().contains("was not sent"));
    }

    private static Stream<Arguments> backendErrors() {
        return Stream.of(
                Arguments.of("token_invalid", "expired", "reconnect first"),
                Arguments.of("treasury_forbidden", "forbidden", "not allowed to update the treasury"),
                Arguments.of("invalid_request", "amount must use a supported denomination", "supported denomination"),
                Arguments.of("treasury_unavailable", "sheet update failed", "Google Sheet could not be updated"),
                Arguments.of("mod_version_unsupported", "old client", "update SeqMod"));
    }

    private static boolean submit(TestContext context, String reason) {
        return context.manager.submit(
                "cinfrascitizen", true, "2stx", "Solo", reason, notice -> context.feedback.add(notice.text()));
    }

    @Test
    void aReplyHandedToTheGameThreadInTheTimeoutsLastTickStillSettlesTheRequest() {
        java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(1_000);
        com.seqwawa.seq.client.TickQueue gameThread = new com.seqwawa.seq.client.TickQueue(now::get);
        List<String> feedback = new ArrayList<>();
        // As the game wires it: the timeout runs on the game thread, in order with the socket's replies.
        TreasuryOutManager manager = new TreasuryOutManager(() -> "request-1", request -> true,
                (task, delay) -> gameThread.after(delay.toMillis(), task)::cancel);
        manager.submit("cinfrascitizen", true, "2stx", "Solo", "season payout", notice -> feedback.add(notice.text()));

        now.addAndGet(TreasuryOutManager.REQUEST_TIMEOUT.toMillis() - 10);
        gameThread.execute(() -> manager.handleRecorded(new TreasuryOutRecordedMessage(
                "treasury_out_recorded", "request-1", "Season 32", 7, "2stx", "Solo", "season payout", "2026-11-19")));
        now.addAndGet(10);
        gameThread.runDue();

        assertTrue(feedback.getLast().startsWith("Treasury OUT recorded: 2stx"), feedback.getLast());
        assertFalse(manager.isPending("request-1"));
    }

    private static TestContext contextWithIds(String... ids) {
        AtomicInteger idCalls = new AtomicInteger();
        Supplier<String> factory = () -> ids[idCalls.getAndIncrement()];
        List<TreasuryOutRequest> sent = new ArrayList<>();
        FakeTimeoutScheduler scheduler = new FakeTimeoutScheduler();
        TreasuryOutManager manager = new TreasuryOutManager(factory, request -> {
            sent.add(request);
            return true;
        }, scheduler);
        return new TestContext(manager, sent, new ArrayList<>(), scheduler, idCalls);
    }

    private record TestContext(
            TreasuryOutManager manager,
            List<TreasuryOutRequest> sent,
            List<String> feedback,
            FakeTimeoutScheduler scheduler,
            AtomicInteger idCalls) {}

    private static final class FakeTimeoutScheduler implements TreasuryOutManager.TimeoutScheduler {
        private Runnable timeout;
        private Duration delay;
        private boolean cancelled;

        @Override
        public TreasuryOutManager.Cancellable schedule(Runnable task, Duration delay) {
            this.timeout = task;
            this.delay = delay;
            return () -> cancelled = true;
        }

        private void runTimeout() {
            assertEquals(TreasuryOutManager.REQUEST_TIMEOUT, delay);
            timeout.run();
        }
    }
}
