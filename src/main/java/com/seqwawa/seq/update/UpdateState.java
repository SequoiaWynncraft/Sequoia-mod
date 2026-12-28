package com.seqwawa.seq.update;

import java.net.URI;
import java.time.Instant;
import java.util.Locale;

public sealed interface UpdateState {
    String BETA = "-beta.";

    record Idle() implements UpdateState {}

    record Checking(boolean manual) implements UpdateState {}

    record UpToDate(String running, ReleaseNotes notes) implements UpdateState {}

    record CheckFailed(String reason, Attempt previous) implements UpdateState {}

    record Available(Release release, Attempt previous) implements UpdateState {}

    record Attention(Attempt previous) implements UpdateState {}

    record WaitingForInstaller(Attempt previous, long pid, Instant since) implements UpdateState {}

    record Downloading(Release release, boolean exitAfter, ReleaseDownload.Transfer transfer) implements UpdateState {
        public long received() {
            return transfer.received();
        }

        public long total() {
            return transfer.total();
        }

        public long secondsWithoutData() {
            return transfer.sinceData().toSeconds();
        }
    }

    record Installing(Release release, boolean exitAfter) implements UpdateState {}

    record Installed(Release release) implements UpdateState {}

    record Staged(Release release) implements UpdateState {}

    record Failed(Release release, boolean exitAfter, String reason) implements UpdateState {}

    record ManualOnly(Release release, String reason) implements UpdateState {}

    record Incompatible(Release release, String reason) implements UpdateState {}

    record Release(String tag, String version, URI page, Asset jar, Asset checksum, String sha256, ReleaseNotes notes) {
        public boolean downloadedCopy() {
            return jar.url() == null;
        }

        public String shownTag() {
            return shown(tag);
        }
    }

    record Asset(String name, URI url, long size) {}

    record Attempt(String target, UpdateRecord.Phase phase, String detail) {}

    static boolean isBeta(String version) {
        return version.contains(BETA);
    }

    static String shown(String version) {
        return version.replace(BETA, " beta ");
    }

    static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f MB", bytes / 1_000_000.0);
    }
}
