package com.seqwawa.seq.update;

import static com.seqwawa.seq.update.UpdateFixtures.Body;
import static com.seqwawa.seq.update.UpdateFixtures.await;
import static com.seqwawa.seq.update.UpdateFixtures.fastLimits;
import static com.seqwawa.seq.update.UpdateFixtures.modJar;
import static com.seqwawa.seq.update.UpdateFixtures.sha256;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

@Execution(ExecutionMode.CONCURRENT)
class UpdateLifecycleTest {
    private static final Duration WAIT = Duration.ofSeconds(20);
    private static final String JAR_PATH = "/download/sequoia-1.12.0.jar";

    @TempDir
    Path gameDir;

    private UpdateFixtures.Server server;
    private UpdateFixtures.FakeGame game;
    private byte[] release;
    private final List<Process> processes = new java.util.ArrayList<>();
    private final List<ProcessHandle> helpers = new java.util.ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        server = new UpdateFixtures.Server();
        game = new UpdateFixtures.FakeGame(gameDir);
        release = modJar("1.12.0");
        server.release("v1.12.0", release, true);
    }

    @AfterEach
    void tearDown() throws Exception {
        server.close();
        for (Process process : processes) process.destroyForcibly();
        for (ProcessHandle helper : helpers) {
            helper.destroyForcibly();
            helper.onExit().get(WAIT.toSeconds(), TimeUnit.SECONDS);
        }
        Files.walk(gameDir).forEach(path -> path.toFile().setWritable(true));
    }

    private UpdateManager manager() {
        return UpdateFixtures.manager(game, server, fastLimits());
    }

    private static UpdateState awaitState(UpdateManager manager, Class<? extends UpdateState> type) throws InterruptedException {
        try {
            await(() -> type.isInstance(manager.state()), WAIT, type.getSimpleName());
        } catch (AssertionError timedOut) {
            throw new AssertionError(timedOut.getMessage() + " (was " + manager.state() + ")");
        }
        return manager.state();
    }

    private Path pending() {
        return game.updates().resolve("sequoia-1.12.0.jar.pending");
    }

    private Path recordFile() {
        return game.updates().resolve(UpdateRecord.FILE);
    }

    private UpdateRecord.Data record() throws IOException {
        return UpdateRecord.read(recordFile());
    }

    private void writeRecord(UpdateRecord.Phase phase, UpdateRecord.Method method, Instant updated) throws IOException {
        UpdateRecord.write(recordFile(), new UpdateRecord.Data("v1.12.0", "1.11.1", "sequoia-1.12.0.jar", sha256(release),
                release.length, method, phase, game.mods().resolve("sequoia-1.11.1.jar").toString(), 0, null, null,
                phase == UpdateRecord.Phase.FAILED ? "AccessDeniedException: mods" : null, updated));
    }

    @Test
    void startupOffersANewerReleaseInThePrompt() throws Exception {
        UpdateManager manager = manager();
        long before = System.nanoTime();
        manager.start(true);
        assertTrue(Duration.ofNanos(System.nanoTime() - before).toMillis() < 500, "start does not wait on the network");

        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);

        assertEquals("v1.12.0", available.release().tag());
        assertFalse(available.release().downloadedCopy());
        assertEquals(List.of(true), game.prompts);
    }

    @Test
    void updateShowsProgressThenInstallsAndKeepsThePreviousJarUntilItRuns() throws Exception {
        server.file(JAR_PATH, Body.of(release).paced(4_000, 50));
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);

        manager.update(false);
        var downloading = (UpdateState.Downloading) awaitState(manager, UpdateState.Downloading.class);
        await(() -> downloading.received() > 0, WAIT, "progress");
        awaitState(manager, UpdateState.Installed.class);

        assertArrayEquals(release, Files.readAllBytes(game.mods().resolve("sequoia-1.12.0.jar")));
        assertTrue(Files.exists(game.mods().resolve("sequoia-1.11.1.jar.previous")));
        assertFalse(Files.exists(game.mods().resolve("sequoia-1.11.1.jar")));
        assertEquals(UpdateRecord.Phase.INSTALLED, record().phase());
        assertEquals(0, game.stops.get());
    }

    @Test
    void updateAndExitClosesTheGameOnlyAfterASuccessfulInstall() throws Exception {
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);
        manager.update(true);
        awaitState(manager, UpdateState.Installed.class);
        assertEquals(1, game.stops.get());
        manager.exitNow();
        assertEquals(1, game.stops.get(), "exit is requested once");
    }

    @Test
    void aFailedDownloadIsShownAndNeverClosesTheGame() throws Exception {
        byte[] other = modJar("1.12.0");
        other[other.length - 1] ^= 1;
        server.file(JAR_PATH, Body.of(other));
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);

        manager.update(true);
        var failed = (UpdateState.Failed) awaitState(manager, UpdateState.Failed.class);

        assertEquals("The download does not match the release's checksum", failed.reason());
        assertEquals(0, game.stops.get());
        assertFalse(Files.exists(pending()));
        assertTrue(Files.exists(game.mods().resolve("sequoia-1.11.1.jar")));
    }

    @Test
    void cancelOffersTheReleaseAgainWithNothingLeftBehind() throws Exception {
        server.file(JAR_PATH, Body.of(release).stallingAfter(10_000));
        UpdateManager manager = new UpdateManager(game, "SequoiaWynncraft/Sequoia-mod", server.uri("/releases"),
                new ReleaseDownload.Limits(Duration.ofSeconds(5), Duration.ofSeconds(5), Duration.ofSeconds(60),
                        Duration.ofSeconds(120), 1024, Duration.ofMillis(50)), Duration.ofMillis(100), Duration.ofSeconds(1));
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);
        manager.update(true);
        var downloading = (UpdateState.Downloading) awaitState(manager, UpdateState.Downloading.class);
        await(() -> downloading.received() > 0, WAIT, "first bytes");

        manager.cancel();
        awaitState(manager, UpdateState.Available.class);

        assertFalse(Files.exists(game.updates().resolve("sequoia-1.12.0.jar.download")));
        assertFalse(Files.exists(recordFile()));
        assertEquals(0, game.stops.get());
    }

    @Test
    void repeatedClicksStartOneDownload() throws Exception {
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);
        manager.update(false);
        manager.update(false);
        manager.update(true);
        manager.retry();
        awaitState(manager, UpdateState.Installed.class);
        assertEquals(1, server.requests(JAR_PATH));
        assertEquals(0, game.stops.get(), "the later Update + Exit click was ignored");
    }

    @Test
    void retryAfterAFailureDownloadsAgain() throws Exception {
        server.file(JAR_PATH, Body.of(release).stallingAfter(10_000));
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);
        manager.update(false);
        assertTrue(((UpdateState.Failed) awaitState(manager, UpdateState.Failed.class)).reason().startsWith("No data received"));

        try (var fixed = new UpdateFixtures.Server()) {
            fixed.release("v1.12.0", release, true);
            UpdateManager again = UpdateFixtures.manager(game, fixed, fastLimits());
            again.start(true);
            awaitState(again, UpdateState.Available.class);
            again.update(false);
            awaitState(again, UpdateState.Installed.class);
        }
    }

    @Test
    void aVerifiedStagedFileIsInstalledWithoutDownloadingAgain() throws Exception {
        Files.createDirectories(game.updates());
        Files.write(pending(), release);
        writeRecord(UpdateRecord.Phase.STAGED, UpdateRecord.Method.WINDOWS_HELPER, Instant.now());
        UpdateManager manager = manager();
        manager.start(true);

        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        assertTrue(available.previous().detail().contains("Minecraft closed before the installer started"));
        manager.update(false);
        awaitState(manager, UpdateState.Installed.class);

        assertEquals(0, server.requests(JAR_PATH));
    }

    private static final String CHECKSUM_PATH = JAR_PATH + ".sha256";

    @Test
    void aRecoveredCopyIsReusedWhenTheReleaseListsOnlyAChecksumFile() throws Exception {
        server.release("v1.12.0", release, false);
        Files.createDirectories(game.updates());
        Files.write(pending(), release);
        writeRecord(UpdateRecord.Phase.STAGED, UpdateRecord.Method.WINDOWS_HELPER, Instant.now());
        UpdateManager manager = manager();
        manager.start(true);
        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        assertNull(available.release().sha256(), "the release lists no digest");

        manager.update(false);
        awaitState(manager, UpdateState.Installed.class);

        assertEquals(0, server.requests(JAR_PATH), "the verified copy is installed, not downloaded again");
        assertEquals(1, server.requests(CHECKSUM_PATH));
        assertArrayEquals(release, Files.readAllBytes(game.mods().resolve("sequoia-1.12.0.jar")));
    }

    @Test
    void withOnlyAChecksumFileAStagedCopyWithOtherBytesIsReplaced() throws Exception {
        server.release("v1.12.0", release, false);
        Files.createDirectories(game.updates());
        byte[] tampered = release.clone();
        tampered[tampered.length / 2] ^= 1;
        Files.write(pending(), tampered);
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);

        manager.update(false);
        awaitState(manager, UpdateState.Installed.class);

        assertEquals(1, server.requests(JAR_PATH));
        assertArrayEquals(release, Files.readAllBytes(game.mods().resolve("sequoia-1.12.0.jar")));
    }

    @Test
    void aRecoveredCopyOfAReleaseThatWasSinceReplacedIsDownloadedAgain() throws Exception {
        byte[] earlierBuild = modJar("seq", "1.12.0", UpdateFixtures.DEPENDS, 30_000);
        Files.createDirectories(game.updates());
        Files.write(pending(), earlierBuild);
        UpdateRecord.write(recordFile(), new UpdateRecord.Data("v1.12.0", "1.11.1", "sequoia-1.12.0.jar",
                sha256(earlierBuild), earlierBuild.length, UpdateRecord.Method.WINDOWS_HELPER, UpdateRecord.Phase.STAGED,
                game.mods().resolve("sequoia-1.11.1.jar").toString(), 0, null, null, null, Instant.now()));
        server.release("v1.12.0", release, false);
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);

        manager.update(false);
        awaitState(manager, UpdateState.Installed.class);

        assertEquals(1, server.requests(JAR_PATH));
        assertArrayEquals(release, Files.readAllBytes(game.mods().resolve("sequoia-1.12.0.jar")));
    }

    @Test
    void aStagedFileWithTheRightNameButOtherBytesIsNeverInstalled() throws Exception {
        Files.createDirectories(game.updates());
        byte[] tampered = release.clone();
        tampered[tampered.length / 2] ^= 1;
        Files.write(pending(), tampered);
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);

        manager.update(false);
        awaitState(manager, UpdateState.Installed.class);

        assertEquals(1, server.requests(JAR_PATH));
        assertArrayEquals(release, Files.readAllBytes(game.mods().resolve("sequoia-1.12.0.jar")));
    }

    @Test
    void anIncompatibleReleaseIsExplainedAndNotDownloadedAgainByAnUnchangedGame() throws Exception {
        byte[] needsNewer = modJar("seq", "1.12.0", "{\"minecraft\":\"1.21.12\"}", 1000);
        server.release("v1.12.0", needsNewer, true);
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);
        manager.update(false);

        var incompatible = (UpdateState.Incompatible) awaitState(manager, UpdateState.Incompatible.class);
        assertEquals("Sequoia 1.12.0 needs minecraft 1.21.12; this game has 1.21.11", incompatible.reason());
        assertFalse(Files.exists(pending()));
        assertTrue(Files.exists(game.mods().resolve("sequoia-1.11.1.jar")));

        UpdateManager restarted = manager();
        restarted.start(true);
        awaitState(restarted, UpdateState.Incompatible.class);
        assertEquals(1, server.requests(JAR_PATH), "an unchanged game does not download it again");

        game.installed.put("minecraft", "1.21.12");
        UpdateManager upgraded = manager();
        upgraded.start(true);
        awaitState(upgraded, UpdateState.Available.class);
    }

    private byte[] incompatibleChecksumOnlyRelease() throws Exception {
        byte[] needsNewer = modJar("seq", "1.12.0", "{\"minecraft\":\"1.21.12\"}", 1000);
        server.release("v1.12.0", needsNewer, false);
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);
        manager.update(false);
        awaitState(manager, UpdateState.Incompatible.class);
        return needsNewer;
    }

    @Test
    void withOnlyAChecksumFileAnUnchangedIncompatibleReleaseIsNotDownloadedAgain() throws Exception {
        incompatibleChecksumOnlyRelease();
        assertEquals(1, server.requests(CHECKSUM_PATH));

        UpdateManager restarted = manager();
        restarted.start(true);
        var incompatible = (UpdateState.Incompatible) awaitState(restarted, UpdateState.Incompatible.class);
        assertEquals("Sequoia 1.12.0 needs minecraft 1.21.12; this game has 1.21.11", incompatible.reason());
        assertEquals(1, server.requests(JAR_PATH), "an unchanged release is not downloaded again");
        assertEquals(2, server.requests(CHECKSUM_PATH), "its checksum file shows it is unchanged");

        int requests = server.requests();
        UpdateManager offline = manager();
        offline.start(false);
        Thread.sleep(300);
        assertInstanceOf(UpdateState.Idle.class, offline.state());
        assertEquals(requests, server.requests(), "with checks off nothing goes online");

        game.installed.put("minecraft", "1.21.12");
        UpdateManager upgraded = manager();
        upgraded.start(true);
        awaitState(upgraded, UpdateState.Available.class);
        assertEquals(2, server.requests(CHECKSUM_PATH), "a changed game is offered it without reading the checksum");
    }

    @Test
    void withOnlyAChecksumFileAReplacedIncompatibleReleaseIsOfferedAgain() throws Exception {
        incompatibleChecksumOnlyRelease();
        server.release("v1.12.0", release, false);

        UpdateManager restarted = manager();
        restarted.start(true);
        awaitState(restarted, UpdateState.Available.class);
        restarted.update(false);
        awaitState(restarted, UpdateState.Installed.class);

        assertArrayEquals(release, Files.readAllBytes(game.mods().resolve("sequoia-1.12.0.jar")));
    }

    @Test
    void aChecksumFileThatCannotBeReadFailsTheCheckInsteadOfRepeatingTheOldVerdict() throws Exception {
        byte[] needsNewer = incompatibleChecksumOnlyRelease();
        String sidecar = sha256(needsNewer) + "  sequoia-1.12.0.jar\n";
        server.file(CHECKSUM_PATH, Body.of(sidecar.getBytes(java.nio.charset.StandardCharsets.UTF_8)).stallingAfter(10));

        UpdateManager restarted = manager();
        restarted.start(true);
        var failed = (UpdateState.CheckFailed) awaitState(restarted, UpdateState.CheckFailed.class);
        assertEquals("No data received for 1 s (checksum file)", failed.reason());

        server.text(CHECKSUM_PATH, 200, sidecar);
        restarted.checkNow();
        awaitState(restarted, UpdateState.Incompatible.class);
        assertEquals(1, server.requests(JAR_PATH));
    }

    @Test
    void aJarLoadedFromOutsideTheModsFolderIsNotReplaced() throws Exception {
        Path elsewhere = Files.createDirectories(gameDir.resolve("elsewhere")).resolve("sequoia-1.11.1.jar");
        Files.write(elsewhere, modJar("1.11.1"));
        game.runningJar = Optional.of(elsewhere);
        UpdateManager manager = manager();
        manager.start(true);

        var manual = (UpdateState.ManualOnly) awaitState(manager, UpdateState.ManualOnly.class);

        assertTrue(manual.reason().contains("outside this instance's mods folder"), manual.reason());
        manager.update(false);
        assertInstanceOf(UpdateState.ManualOnly.class, manager.state());
        assertEquals(0, server.requests(JAR_PATH));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void anUnwritableModsFolderNeedsAManualInstall() throws Exception {
        Files.setPosixFilePermissions(game.mods(), PosixFilePermissions.fromString("r-xr-xr-x"));
        UpdateManager manager = manager();
        manager.start(true);
        assertTrue(((UpdateState.ManualOnly) awaitState(manager, UpdateState.ManualOnly.class)).reason().contains("not writable"));
    }

    @Test
    void withChecksOffAStagedUpdateIsOfferedFromDiskWithoutGoingOnline() throws Exception {
        Files.createDirectories(game.updates());
        Files.write(pending(), release);
        writeRecord(UpdateRecord.Phase.STAGED, UpdateRecord.Method.WINDOWS_HELPER, Instant.now());
        UpdateManager manager = manager();
        manager.start(false);

        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        assertTrue(available.release().downloadedCopy());
        manager.update(false);
        awaitState(manager, UpdateState.Installed.class);

        assertEquals(0, server.requests());
        assertArrayEquals(release, Files.readAllBytes(game.mods().resolve("sequoia-1.12.0.jar")));
    }

    @Test
    void withChecksOffAFailureIsShownAndOnlyAnExplicitCheckGoesOnline() throws Exception {
        writeRecord(UpdateRecord.Phase.FAILED, UpdateRecord.Method.IN_PROCESS, Instant.now());
        UpdateManager manager = manager();
        manager.start(false);

        var attention = (UpdateState.Attention) awaitState(manager, UpdateState.Attention.class);
        assertEquals("Last update to v1.12.0 failed: AccessDeniedException: mods", attention.previous().detail());
        Thread.sleep(300);
        assertEquals(0, server.requests());

        manager.checkNow();
        awaitState(manager, UpdateState.Available.class);
        assertEquals(1, server.requests());
        assertEquals(1, server.requests("/releases/latest"));
    }

    @Test
    void withChecksOffAndNothingRecordedNothingHappens() throws Exception {
        UpdateManager manager = manager();
        manager.start(false);
        Thread.sleep(300);
        assertInstanceOf(UpdateState.Idle.class, manager.state());
        assertEquals(0, server.requests());
        assertEquals(List.of(), game.prompts);
    }

    @Test
    void theRunningTargetConfirmsSuccessAndClearsWhatTheAttemptKept() throws Exception {
        Path backup = game.mods().resolve("sequoia-1.11.1.jar.previous");
        Files.writeString(backup, "previous");
        writeRecord(UpdateRecord.Phase.INSTALLED, UpdateRecord.Method.IN_PROCESS, Instant.now().minusSeconds(120));
        game.running = "1.12.0";
        game.runningJar = Optional.of(game.mods().resolve("sequoia-1.12.0.jar"));
        UpdateManager manager = manager();
        manager.start(true);

        UpdateState upToDate = awaitState(manager, UpdateState.UpToDate.class);

        assertEquals(List.of("Sequoia updated: Sequoia 1.12.0 is running. /seq update shows what's new."), game.toasts);
        assertFalse(Files.exists(recordFile()));
        assertFalse(Files.exists(backup));
        assertEquals(List.of("One line a player reads at once."), ((UpdateState.UpToDate) upToDate).notes().summary());
    }

    @Test
    void aRunningVersionNewerThanTheLatestReleaseShowsNoNotes() throws Exception {
        game.running = "1.13.0";
        UpdateManager manager = manager();
        manager.start(true);

        UpdateState upToDate = awaitState(manager, UpdateState.UpToDate.class);

        assertTrue(((UpdateState.UpToDate) upToDate).notes().isEmpty(), "1.12.0's notes are not 1.13.0's");
    }

    @Test
    void anOlderTargetIsStaleAndQuietlyDiscarded() throws Exception {
        UpdateRecord.write(recordFile(), new UpdateRecord.Data("v1.11.0", "1.10.0", "sequoia-1.11.0.jar", sha256(release),
                release.length, UpdateRecord.Method.IN_PROCESS, UpdateRecord.Phase.FAILED, null, 0, null, null, "x",
                Instant.now()));
        UpdateManager manager = manager();
        manager.start(false);
        await(() -> !Files.exists(recordFile()), WAIT, "record removed");
        assertEquals(List.of(), game.toasts);
    }

    @Test
    void anUnreadableRecordIsDiscardedWithoutBlockingStartup() throws Exception {
        Files.createDirectories(game.updates());
        Files.writeString(recordFile(), "format=99\n");
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);
        assertFalse(Files.exists(recordFile()));
    }

    @Test
    void notesStateOnlyWhatTheRecordAndTheDiskShow() throws Exception {
        record Case(UpdateRecord.Phase phase, UpdateRecord.Method method, String expected) {}
        for (Case c : List.of(
                new Case(UpdateRecord.Phase.APPLYING, UpdateRecord.Method.IN_PROCESS,
                        "The previous install of v1.12.0 stopped before finishing. Sequoia 1.11.1 is running."),
                new Case(UpdateRecord.Phase.APPLYING, UpdateRecord.Method.WINDOWS_HELPER,
                        "The installer for v1.12.0 stopped before finishing (see updates/update-helper.log). Sequoia 1.11.1 is running."),
                new Case(UpdateRecord.Phase.INSTALLED, UpdateRecord.Method.WINDOWS_HELPER,
                        "v1.12.0 was installed but Minecraft started 1.11.1. Another copy of Sequoia or your launcher may have replaced it."))) {
            writeRecord(c.phase(), c.method(), Instant.now().minusSeconds(300));
            UpdateManager manager = manager();
            manager.start(false);
            var attention = (UpdateState.Attention) awaitState(manager, UpdateState.Attention.class);
            assertEquals(c.expected(), attention.previous().detail());
        }
    }

    @Test
    void anInstallFinishedAfterThisGameStartedNeedsOnlyARestart() throws Exception {
        game.jvmStart = Instant.now().minusSeconds(5);
        writeRecord(UpdateRecord.Phase.INSTALLED, UpdateRecord.Method.WINDOWS_HELPER, Instant.now());
        UpdateManager manager = manager();
        manager.start(true);
        var installed = (UpdateState.Installed) awaitState(manager, UpdateState.Installed.class);
        assertEquals("v1.12.0", installed.release().tag());
        assertEquals(0, server.requests());
    }

    private UpdateManager staged() throws Exception {
        game.windows = true;
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);
        manager.update(false);
        awaitState(manager, UpdateState.Staged.class);
        return manager;
    }

    @Test
    void onWindowsTheUpdateIsStagedForExitAndCanBeWithdrawn() throws Exception {
        UpdateManager manager = staged();
        assertEquals(UpdateRecord.Phase.STAGED, record().phase());
        assertTrue(Files.exists(pending()));
        assertEquals(1, game.hooks.size());

        manager.cancelStaged();
        awaitState(manager, UpdateState.Available.class);
        await(() -> !Files.exists(recordFile()), WAIT, "the install is withdrawn");
        game.hooks.getFirst().run();
        assertEquals(List.of(), game.helpers, "a withdrawn install starts no helper");

        UpdateManager restarted = manager();
        restarted.start(false);
        await(() -> !Files.exists(pending()), WAIT, "the next start removes the unreferenced download");
    }

    @Test
    void cancellingARecoveredStagedInstallStillOffersAWorkingInstall() throws Exception {
        Files.createDirectories(game.updates());
        Files.write(pending(), release);
        writeRecord(UpdateRecord.Phase.STAGED, UpdateRecord.Method.WINDOWS_HELPER, Instant.now());
        game.windows = true;
        UpdateManager manager = manager();
        manager.start(false);
        assertTrue(((UpdateState.Available) awaitState(manager, UpdateState.Available.class)).release().downloadedCopy());
        manager.update(false);
        awaitState(manager, UpdateState.Staged.class);

        manager.cancelStaged();
        var offered = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        await(() -> !Files.exists(recordFile()), WAIT, "the install is withdrawn");

        assertTrue(offered.release().downloadedCopy());
        assertTrue(Files.exists(pending()), "the verified download the prompt offers is still there");
        game.hooks.getFirst().run();
        assertEquals(List.of(), game.helpers, "nothing installs at exit");
        manager.update(false);
        awaitState(manager, UpdateState.Staged.class);
        assertEquals(UpdateRecord.Phase.STAGED, record().phase());
        assertEquals(0, server.requests());
    }

    @Test
    void anInstallerThatCannotStartIsRecordedAsSuch() throws Exception {
        staged();
        game.failHelperStart = true;
        game.hooks.getFirst().run();
        UpdateRecord.Data result = record();
        assertEquals(UpdateRecord.Phase.FAILED, result.phase());
        assertEquals("The installer could not start: Cannot run program", result.detail());
    }

    private Process exitWithHelperWaiting() throws Exception {
        staged();
        Process stillRunning = Sleeper.start();
        processes.add(stillRunning);
        game.pid = stillRunning.pid();
        game.hooks.getFirst().run();
        UpdateRecord.Data launched = record();
        assertEquals(UpdateRecord.Phase.LAUNCHED, launched.phase(), String.valueOf(launched));
        assertTrue(launched.helperPid() > 0);
        ProcessHandle.of(launched.helperPid()).ifPresent(helpers::add);
        await(() -> UpdateManager.lockHeld(game.updates().resolve(UpdateApplier.LOCK_FILE)), WAIT, "installer lock");
        return stillRunning;
    }

    private UpdateManager relaunch() throws IOException {
        game = new UpdateFixtures.FakeGame(gameDir);
        game.windows = true;
        game.jvmStart = Instant.now();
        return manager();
    }

    @Test
    void aQuickRelaunchWaitsForTheRunningInstallerThenNeedsOnlyARestart() throws Exception {
        Process previousGame = exitWithHelperWaiting();
        UpdateManager manager = relaunch();
        manager.start(true);

        awaitState(manager, UpdateState.WaitingForInstaller.class);
        Thread.sleep(400);
        manager.update(false);
        manager.checkNow();
        assertInstanceOf(UpdateState.WaitingForInstaller.class, manager.state());
        for (Path owned : List.of(pending(), recordFile(), game.updates().resolve(UpdateManager.HELPER_JAR),
                game.updates().resolve(UpdateApplier.LOCK_FILE))) assertTrue(Files.exists(owned), owned + " left alone");

        previousGame.destroy();
        var installed = (UpdateState.Installed) awaitState(manager, UpdateState.Installed.class);
        assertEquals("v1.12.0", installed.release().tag());
        assertArrayEquals(release, Files.readAllBytes(game.mods().resolve("sequoia-1.12.0.jar")));
    }

    @Test
    void aRelaunchSeesTheInstallersFailureOnceItEnds() throws Exception {
        Process previousGame = exitWithHelperWaiting();
        UpdateManager manager = relaunch();
        manager.start(true);
        awaitState(manager, UpdateState.WaitingForInstaller.class);

        byte[] changed = release.clone();
        changed[10] ^= 1;
        Files.write(pending(), changed);
        previousGame.destroy();

        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        assertEquals("Last update to v1.12.0 failed: The staged update changed since it was verified",
                available.previous().detail());
        assertTrue(Files.exists(game.mods().resolve("sequoia-1.11.1.jar")));
    }

    @Test
    void anInstallerThatDiedLeavesTheFilesToTheGameAgain() throws Exception {
        exitWithHelperWaiting();
        long helper = record().helperPid();
        ProcessHandle.of(helper).orElseThrow().destroyForcibly();
        UpdateManager manager = relaunch();
        manager.start(false);

        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        assertTrue(available.release().downloadedCopy(), "the verified download is still offered");
        assertEquals("The installer for v1.12.0 stopped before finishing (see updates/update-helper.log). "
                + "Sequoia 1.11.1 is running.", available.previous().detail());
        assertFalse(Files.exists(game.updates().resolve(UpdateManager.HELPER_JAR)));
    }

    @Test
    void aReusedProcessIdIsNotMistakenForTheInstaller() throws Exception {
        Process unrelated = Sleeper.start();
        processes.add(unrelated);
        UpdateRecord.Data launched = new UpdateRecord.Data("v1.12.0", "1.11.1", "sequoia-1.12.0.jar", sha256(release),
                release.length, UpdateRecord.Method.WINDOWS_HELPER, UpdateRecord.Phase.LAUNCHED, null, unrelated.pid(),
                Instant.EPOCH.toString(), null, null, Instant.now());
        UpdateManager manager = manager();
        assertFalse(manager.installerAlive(launched, game.updates()));
    }

    @Test
    void withoutAStartInstantOnlyTheLockDecidesAfterAShortGrace() throws Exception {
        Process launchedHelper = Sleeper.start();
        processes.add(launchedHelper);
        UpdateManager manager = manager();
        UpdateRecord.Data fresh = new UpdateRecord.Data("v1.12.0", "1.11.1", "sequoia-1.12.0.jar", sha256(release),
                release.length, UpdateRecord.Method.WINDOWS_HELPER, UpdateRecord.Phase.LAUNCHED, null, launchedHelper.pid(),
                null, null, null, Instant.now());
        assertTrue(manager.installerAlive(fresh, game.updates()), "just launched, before it takes the lock");
        UpdateRecord.Data old = new UpdateRecord.Data(fresh.target(), fresh.from(), fresh.jar(), fresh.sha256(), fresh.size(),
                fresh.method(), fresh.phase(), null, fresh.helperPid(), null, null, null, Instant.now().minusSeconds(5));
        assertFalse(manager.installerAlive(old, game.updates()));
        assertNull(old.helperStart());
    }

    private byte[] smallUpdate() throws IOException {
        byte[] fix = modJar("1.11.2");
        server.release("v1.11.2", fix, true);
        return fix;
    }

    private void restartAs(String version) {
        game.running = version;
        game.runningJar = Optional.of(game.mods().resolve("sequoia-" + version + ".jar"));
        game.jvmStart = Instant.now().plusSeconds(1);
    }

    @Test
    void aSmallUpdateInstallsWhenTheGameClosesWithoutAWord() throws Exception {
        byte[] fix = smallUpdate();
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Staged.class);

        assertTrue(Files.exists(game.mods().resolve("sequoia-1.11.1.jar")), "the running JAR stays in place while playing");
        assertFalse(Files.exists(game.mods().resolve("sequoia-1.11.2.jar")));

        game.hooks.getFirst().run();
        assertArrayEquals(fix, Files.readAllBytes(game.mods().resolve("sequoia-1.11.2.jar")));
        assertFalse(Files.exists(game.mods().resolve("sequoia-1.11.1.jar")));
        assertEquals(UpdateRecord.Phase.INSTALLED, record().phase());

        restartAs("1.11.2");
        UpdateManager restarted = manager();
        restarted.start(true);
        awaitState(restarted, UpdateState.UpToDate.class);
        assertFalse(Files.exists(recordFile()));
        assertEquals(List.of(), game.toasts);
        assertEquals(List.of(), game.prompts);
        assertEquals(0, game.stops.get());
    }

    @Test
    void onWindowsAQuickRelaunchDuringASmallUpdateStaysQuiet() throws Exception {
        byte[] fix = smallUpdate();
        game.windows = true;
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Staged.class);
        assertEquals(List.of(), game.prompts);
        Process previousGame = Sleeper.start();
        processes.add(previousGame);
        game.pid = previousGame.pid();
        game.hooks.getFirst().run();
        ProcessHandle.of(record().helperPid()).ifPresent(helpers::add);
        await(() -> UpdateManager.lockHeld(game.updates().resolve(UpdateApplier.LOCK_FILE)), WAIT, "installer lock");

        UpdateManager relaunched = relaunch();
        relaunched.start(true);
        awaitState(relaunched, UpdateState.WaitingForInstaller.class);
        previousGame.destroy();
        awaitState(relaunched, UpdateState.Installed.class);
        assertArrayEquals(fix, Files.readAllBytes(game.mods().resolve("sequoia-1.11.2.jar")));
        assertEquals(List.of(), game.prompts);
    }

    @Test
    void aSmallUpdateThatNeverReachedItsInstallIsStagedAgainWithoutAWord() throws Exception {
        smallUpdate();
        UpdateManager killed = manager();
        killed.start(true);
        awaitState(killed, UpdateState.Staged.class);

        UpdateManager restarted = manager();
        restarted.start(true);
        awaitState(restarted, UpdateState.Staged.class);
        assertEquals(1, server.requests("/download/sequoia-1.11.2.jar"), "the verified download is reused");
        assertEquals(List.of(), game.prompts);
    }

    @Test
    void aSmallUpdateThatFailedToInstallAsksThePlayer() throws Exception {
        smallUpdate();
        UpdateRecord.write(recordFile(), new UpdateRecord.Data("v1.11.2", "1.11.1", "sequoia-1.11.2.jar", sha256(release),
                release.length, UpdateRecord.Method.IN_PROCESS, UpdateRecord.Phase.FAILED, null, 0, null, null,
                "AccessDeniedException: mods", Instant.now()));
        UpdateManager manager = manager();
        manager.start(true);

        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        assertEquals("Last update to v1.11.2 failed: AccessDeniedException: mods", available.previous().detail());
        await(() -> game.prompts.equals(List.of(true)), WAIT, "prompt");
    }

    @Test
    void aSmallUpdateThatCannotInstallItselfStaysQuiet() throws Exception {
        smallUpdate();
        game.runningJar = Optional.empty();
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.ManualOnly.class);
        Thread.sleep(300);
        assertEquals(List.of(), game.prompts);
    }

    @Test
    void askingForUpdatesShowsASmallOneInsteadOfInstallingIt() throws Exception {
        smallUpdate();
        UpdateManager manager = manager();
        manager.start(false);
        manager.checkNow();
        awaitState(manager, UpdateState.Available.class);
        await(() -> game.prompts.equals(List.of(false)), WAIT, "prompt");
        assertEquals(1, server.requests());
    }

    @Test
    void aSmallUpdateChangedOnDiskIsNotInstalled() throws Exception {
        smallUpdate();
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Staged.class);
        Files.write(game.updates().resolve("sequoia-1.11.2.jar.pending"), release);

        game.hooks.getFirst().run();
        assertEquals(UpdateRecord.Phase.FAILED, record().phase());
        assertTrue(Files.exists(game.mods().resolve("sequoia-1.11.1.jar")));
        assertFalse(Files.exists(game.mods().resolve("sequoia-1.11.2.jar")));
    }

    private List<String> jarsInMods() throws IOException {
        try (var files = Files.list(game.mods())) {
            return files.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".jar")).sorted().toList();
        }
    }

    @Test
    void aVersionInstalledByHandWhilePlayingIsLeftAlone() throws Exception {
        for (boolean windows : List.of(false, true)) {
            for (String name : List.of("sequoia-1.12.0.jar", "Sequoia.jar", "sequoia-1.11.1.jar")) {
                tearDown();
                Files.deleteIfExists(recordFile());
                try (var files = Files.list(game.mods())) {
                    for (Path file : files.toList()) Files.delete(file);
                }
                setUp();
                smallUpdate();
                game.windows = windows;
                UpdateManager manager = manager();
                manager.start(true);
                awaitState(manager, UpdateState.Staged.class);

                Files.delete(game.mods().resolve("sequoia-1.11.1.jar"));
                Files.write(game.mods().resolve(name), release);
                game.hooks.getFirst().run();

                assertEquals(List.of(name), jarsInMods());
                assertArrayEquals(release, Files.readAllBytes(game.mods().resolve(name)));
                assertEquals(List.of(), game.helpers);
            }
        }
    }

    @Test
    void aVersionInstalledByHandDuringTheDownloadIsLeftAlone() throws Exception {
        byte[] fix = smallUpdate();
        server.file("/download/sequoia-1.11.2.jar", Body.of(fix).paced(4_000, 50));
        UpdateManager manager = manager();
        manager.start(true);
        var downloading = (UpdateState.Downloading) awaitState(manager, UpdateState.Downloading.class);
        await(() -> downloading.received() > 0, WAIT, "progress");
        Files.write(game.mods().resolve("sequoia-1.11.1.jar"), release);
        awaitState(manager, UpdateState.Staged.class);

        game.hooks.getFirst().run();
        assertEquals(List.of("sequoia-1.11.1.jar"), jarsInMods());
        assertArrayEquals(release, Files.readAllBytes(game.mods().resolve("sequoia-1.11.1.jar")));
    }

    @Test
    void anotherModAddedWhilePlayingDoesNotHoldASmallUpdateBack() throws Exception {
        smallUpdate();
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Staged.class);
        Files.write(game.mods().resolve("othermod.jar"), modJar("othermod", "1.0.0", UpdateFixtures.DEPENDS, 1_000));
        Files.writeString(game.mods().resolve("broken.jar"), "not a zip");

        game.hooks.getFirst().run();
        assertEquals(List.of("broken.jar", "othermod.jar", "sequoia-1.11.2.jar"), jarsInMods());
    }

    @Test
    void onlyAHigherPatchNumberIsASmallUpdate() {
        assertTrue(UpdateManager.isSmall("v1.30.1", "1.30.0"));
        assertTrue(UpdateManager.isSmall("v1.30.12", "1.30.9"));
        for (String target : List.of("v1.31.0", "v1.31.1", "v2.30.1", "v1.30.0", "v1.29.9"))
            assertFalse(UpdateManager.isSmall(target, "1.30.0"), target);
        assertFalse(UpdateManager.isSmall("v1.30.1", "unknown"));
        assertFalse(UpdateManager.isSmall("v1.30.1-beta.1", "1.30.0"));
        assertFalse(UpdateManager.isSmall("v1.30.1", "1.30.0-beta.1"));
    }

    private byte[] publish(String version) throws IOException {
        byte[] jar = modJar(version);
        server.release("v" + version, jar, true);
        return jar;
    }

    private void play(String version) throws IOException {
        Files.deleteIfExists(game.runningJar.orElseThrow());
        restartAs(version);
        Files.write(game.runningJar.orElseThrow(), modJar(version));
        game.jvmStart = Instant.now().minusSeconds(60);
    }

    private UpdateManager waitingAtExit(String tag) throws Exception {
        UpdateManager manager = manager();
        manager.start(true);
        awaitStaged(manager, tag);
        return manager;
    }

    private void awaitStaged(UpdateManager manager, String tag) throws InterruptedException {
        await(() -> manager.state() instanceof UpdateState.Staged staged && staged.release().tag().equals(tag), WAIT,
                tag + " to be staged");
    }

    @Test
    void versionsAreOrderedWithBetasBeforeTheirRelease() {
        List<String> ordered = List.of("1.30.9", "1.31.0-beta.1", "1.31.0-beta.2", "1.31.0-beta.10", "1.31.0", "1.31.1",
                "1.32.0-beta.1", "2.0.0-beta.1");
        for (int target = 0; target < ordered.size(); target++) {
            for (int running = 0; running < ordered.size(); running++) {
                assertEquals(target > running, UpdateManager.isNewer("v" + ordered.get(target), ordered.get(running)),
                        ordered.get(target) + " over " + ordered.get(running));
                assertEquals(Integer.compare(target, running),
                        UpdateManager.compareVersions("v" + ordered.get(target), ordered.get(running)));
            }
        }
    }

    @Test
    void withBetasTheNewestReleaseOfAnyKindInstallsWhenTheGameClosesAndThenSaysSo() throws Exception {
        game.betas = true;
        publish("1.13.0-beta.2");
        byte[] newest = publish("1.13.0-beta.10");
        publish("1.12.1");
        server.release("v1.14.0-rc.1", modJar("1.14.0-rc.1"), true);
        waitingAtExit("v1.13.0-beta.10");

        game.hooks.getFirst().run();
        assertArrayEquals(newest, Files.readAllBytes(game.mods().resolve("sequoia-1.13.0-beta.10.jar")));
        assertFalse(Files.exists(game.mods().resolve("sequoia-1.11.1.jar")));

        restartAs("1.13.0-beta.10");
        UpdateManager restarted = manager();
        restarted.start(true);
        var upToDate = (UpdateState.UpToDate) awaitState(restarted, UpdateState.UpToDate.class);
        assertFalse(upToDate.notes().isEmpty(), "/seq update shows what's new");
        assertEquals(List.of("Sequoia updated: Sequoia 1.13.0 beta 10 is running. /seq update shows what's new."), game.toasts);
        assertEquals(List.of(), game.prompts);
        assertEquals(0, server.requests("/releases/latest"));
    }

    @Test
    void withBetasTheFullReleaseReplacesItsLastBetaWithoutAsking() throws Exception {
        game.betas = true;
        play("1.12.0-beta.3");
        waitingAtExit("v1.12.0");
        assertEquals(List.of(), game.prompts);
    }

    @Test
    void withoutBetasOnlyFullReleasesAreOffered() throws Exception {
        publish("1.13.0-beta.1");
        UpdateManager manager = manager();
        manager.start(true);
        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        assertEquals("v1.12.0", available.release().tag());
        assertEquals(0, server.requests("/releases"));
    }

    @Test
    void aBetaThatFailedToInstallAsksThePlayer() throws Exception {
        game.betas = true;
        publish("1.13.0-beta.1");
        UpdateRecord.write(recordFile(), new UpdateRecord.Data("v1.13.0-beta.1", "1.11.1", "sequoia-1.13.0-beta.1.jar",
                sha256(release), release.length, UpdateRecord.Method.IN_PROCESS, UpdateRecord.Phase.FAILED, null, 0, null, null,
                "AccessDeniedException: mods", Instant.now()));
        UpdateManager manager = manager();
        manager.start(true);
        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        assertEquals("Last update to v1.13.0 beta 1 failed: AccessDeniedException: mods", available.previous().detail());
        await(() -> game.prompts.equals(List.of(true)), WAIT, "prompt");
    }

    @Test
    void turningBetasOnLooksForOneAtOnce() throws Exception {
        play("1.12.0");
        publish("1.13.0-beta.1");
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.UpToDate.class);

        game.betas = true;
        manager.settingsChanged(true);
        awaitStaged(manager, "v1.13.0-beta.1");
        assertEquals(List.of(), game.prompts);
    }

    @Test
    void turningBetasOnReplacesASmallFixThatWaitsForTheGameToClose() throws Exception {
        smallUpdate();
        UpdateManager manager = waitingAtExit("v1.11.2");
        byte[] beta = publish("1.13.0-beta.1");

        game.betas = true;
        manager.settingsChanged(true);
        awaitStaged(manager, "v1.13.0-beta.1");
        assertEquals(1, game.hooks.size());
        game.hooks.getFirst().run();
        assertArrayEquals(beta, Files.readAllBytes(game.mods().resolve("sequoia-1.13.0-beta.1.jar")));
        assertFalse(Files.exists(game.mods().resolve("sequoia-1.11.2.jar")));
        assertEquals(List.of(), game.prompts);
    }

    @Test
    void turningBetasOnKeepsAJarPutInModsByHandWhileAFixWaited() throws Exception {
        smallUpdate();
        UpdateManager manager = waitingAtExit("v1.11.2");
        Files.write(game.mods().resolve("sequoia-1.14.0-beta.1.jar"), modJar("1.14.0-beta.1"));
        publish("1.13.0-beta.1");

        game.betas = true;
        manager.settingsChanged(true);
        awaitStaged(manager, "v1.13.0-beta.1");
        game.hooks.getFirst().run();
        assertEquals(List.of("sequoia-1.11.1.jar", "sequoia-1.14.0-beta.1.jar"), jarsInMods());
    }

    @Test
    void turningBetasOnKeepsAVersionInstalledByHandEarlierInTheSameGame() throws Exception {
        for (String name : List.of("sequoia-1.14.0.jar", "sequoia-1.11.1.jar")) {
            UpdateManager manager = manager();
            manager.start(true);
            awaitState(manager, UpdateState.Available.class);
            Files.write(game.mods().resolve(name), modJar("1.14.0"));
            publish("1.13.0-beta.1");

            game.betas = true;
            manager.settingsChanged(true);
            awaitStaged(manager, "v1.13.0-beta.1");
            List<String> before = jarsInMods();
            game.hooks.forEach(Thread::run);
            assertEquals(before, jarsInMods());
            assertArrayEquals(modJar("1.14.0"), Files.readAllBytes(game.mods().resolve(name)));

            tearDown();
            Files.write(game.mods().resolve("sequoia-1.11.1.jar"), modJar("1.11.1"));
            Files.deleteIfExists(game.mods().resolve("sequoia-1.14.0.jar"));
            Files.deleteIfExists(recordFile());
            setUp();
        }
    }

    @Test
    void turningBetasOffAsksBeforeABiggerFullReleaseThatWaits() throws Exception {
        game.betas = true;
        UpdateManager manager = waitingAtExit("v1.12.0");

        game.betas = false;
        manager.settingsChanged(false);
        awaitState(manager, UpdateState.Available.class);
        await(() -> game.prompts.equals(List.of(true)), WAIT, "prompt");
        game.hooks.getFirst().run();
        assertEquals(List.of("sequoia-1.11.1.jar"), jarsInMods());
        assertFalse(Files.exists(recordFile()), "the next start has no interrupted install to report");
    }

    @Test
    void turningBetasOffNeverDowngradesAndWaitsForANewerFullRelease() throws Exception {
        play("1.13.0-beta.2");
        publish("1.13.0-beta.3");
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.UpToDate.class);
        assertEquals(List.of(), game.prompts);

        publish("1.13.0");
        manager.checkNow();
        await(() -> manager.state() instanceof UpdateState.Available available
                && available.release().tag().equals("v1.13.0"), WAIT, "the full release");
    }

    @Test
    void turningBetasOffWithdrawsABetaThatWaitsForTheGameToClose() throws Exception {
        play("1.12.0");
        game.betas = true;
        publish("1.13.0-beta.1");
        UpdateManager manager = waitingAtExit("v1.13.0-beta.1");

        game.betas = false;
        manager.settingsChanged(false);
        awaitState(manager, UpdateState.UpToDate.class);
        game.hooks.getFirst().run();
        assertTrue(Files.exists(game.mods().resolve("sequoia-1.12.0.jar")));
        assertFalse(Files.exists(game.mods().resolve("sequoia-1.13.0-beta.1.jar")));
        assertFalse(Files.exists(recordFile()));
        assertEquals(List.of(), game.prompts);
    }

    @Test
    void aBetaLeftFromTheLastSessionIsDroppedOnceBetasAreOff() throws Exception {
        play("1.12.0");
        game.betas = true;
        publish("1.13.0-beta.1");
        waitingAtExit("v1.13.0-beta.1");

        game.betas = false;
        UpdateManager restarted = manager();
        restarted.start(false);
        await(() -> !Files.exists(recordFile()), WAIT, "record removed");
        await(() -> !Files.exists(game.updates().resolve("sequoia-1.13.0-beta.1.jar.pending")), WAIT, "download removed");
        assertEquals(List.of(), game.prompts);
    }

    @Test
    void askingBeforeEveryUpdateShowsSmallFixesAndBetasAndInstallsOnlyAfterAClick() throws Exception {
        game.asksFirst = true;
        smallUpdate();
        for (String tag : List.of("v1.11.2", "v1.13.0-beta.1")) {
            game.prompts.clear();
            UpdateManager manager = manager();
            manager.start(true);
            var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
            assertEquals(tag, available.release().tag());
            await(() -> game.prompts.equals(List.of(true)), WAIT, "prompt for " + tag);
            assertEquals(List.of(), game.hooks);
            assertEquals(0, server.requests("/download/sequoia-" + tag.substring(1) + ".jar"));
            game.betas = true;
            publish("1.13.0-beta.1");
        }
        UpdateManager manager = manager();
        manager.start(true);
        awaitState(manager, UpdateState.Available.class);
        manager.update(false);
        awaitState(manager, UpdateState.Installed.class);
    }

    @Test
    void turningAskingOnHoldsBackWhatWouldInstallByItself() throws Exception {
        smallUpdate();
        UpdateManager manager = waitingAtExit("v1.11.2");
        assertEquals(List.of(), game.prompts);

        game.asksFirst = true;
        manager.settingsChanged(false);
        var available = (UpdateState.Available) awaitState(manager, UpdateState.Available.class);
        assertNull(available.previous());
        await(() -> game.prompts.equals(List.of(true)), WAIT, "prompt");
        game.hooks.getFirst().run();
        assertTrue(Files.exists(game.mods().resolve("sequoia-1.11.1.jar")));
        assertFalse(Files.exists(game.mods().resolve("sequoia-1.11.2.jar")));
    }

    @Test
    void turningAskingOnKeepsAnUpdateThePlayerAlreadyChose() throws Exception {
        UpdateManager manager = staged();
        int requests = server.requests();
        game.asksFirst = true;
        manager.settingsChanged(false);
        Thread.sleep(300);
        assertInstanceOf(UpdateState.Staged.class, manager.state());
        assertEquals(requests, server.requests());
    }
}
