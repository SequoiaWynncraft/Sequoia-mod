package com.seqwawa.seq.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.seqwawa.seq.network.BuildConfig;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Release builds leave the chat bridge rig's package out of the JAR (build.gradle), which is only safe
 * while nothing else refers to it: each call into it sits behind {@link BuildConfig#LOCAL_BACKEND},
 * a constant javac compiles out when it is false.
 */
class LocalBridgeRigReleaseTest {

    private static final byte[] DEV_PACKAGE = "com/seqwawa/seq/dev/".getBytes(StandardCharsets.UTF_8);

    @Test
    void noClassOutsideTheRigReferencesItInABuildThatCanShip() throws IOException, URISyntaxException {
        assumeFalse(BuildConfig.LOCAL_BACKEND, "a local build calls the rig, and is never packaged");
        Path classes = Path.of(BuildConfig.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path rig = classes.resolve("com/seqwawa/seq/dev");
        try (Stream<Path> files = Files.walk(classes)) {
            List<String> referring = files.filter(file -> file.toString().endsWith(".class"))
                    .filter(file -> !file.startsWith(rig))
                    .filter(LocalBridgeRigReleaseTest::refersToRig)
                    .map(file -> classes.relativize(file).toString())
                    .toList();
            assertEquals(List.of(), referring);
        }
    }

    private static boolean refersToRig(Path classFile) {
        try {
            byte[] bytes = Files.readAllBytes(classFile);
            outer:
            for (int start = 0; start <= bytes.length - DEV_PACKAGE.length; start++) {
                for (int i = 0; i < DEV_PACKAGE.length; i++) {
                    if (bytes[start + i] != DEV_PACKAGE[i]) {
                        continue outer;
                    }
                }
                return true;
            }
            return false;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
