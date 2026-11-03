package de.mwmrs.nexura.core.testing;

import com.github.dockerjava.api.model.Capability;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.ImageFromDockerfile;

/**
 * Runs the libvips CLI of the production image: builds the {@code runtime-base} stage of
 * {@code deploy/Dockerfile} and keeps a container running like the app's in
 * {@code deploy/compose.yaml}: the app's UID, read-only root, a small {@code /tmp}, no network. The app reaches it through {@code docker exec}
 * ({@code nexura.media.vips-launcher}), so the Docker CLI must be installed.
 */
public class VipsTestResource implements QuarkusTestResourceLifecycleManager {

    private static final String STAGE = "runtime-base";

    private GenericContainer<?> container;

    @Override
    public Map<String, String> start() {
        container = new GenericContainer<>(image())
                .withCommand("sleep", "2147483647")
                .withNetworkMode("none")
                .withTmpFs(Map.of("/tmp", "rw,size=64m,mode=1777"))
                .withCreateContainerCmdModifier(command -> command.withUser("10001:10001").getHostConfig()
                        .withReadonlyRootfs(true)
                        .withCapDrop(Capability.ALL));
        container.start();
        return Map.of("nexura.media.vips-launcher", launcher());
    }

    @Override
    public void stop() {
        if (container != null) {
            container.stop();
        }
    }

    /** The launcher for tests that build their own configuration. */
    public String launcher() {
        return "docker,exec,-i," + container.getContainerId();
    }

    /** Only the stage itself: the build stage needs BuildKit, which Testcontainers does not use. */
    private static ImageFromDockerfile image() {
        String dockerfile;
        try {
            dockerfile = Files.readString(Repository.file("deploy/Dockerfile"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        StringBuilder stage = new StringBuilder();
        boolean inStage = false;
        for (String line : dockerfile.split("\n")) {
            if (line.startsWith("FROM ")) {
                inStage = line.endsWith(" AS " + STAGE);
            }
            if (inStage) {
                stage.append(line).append('\n');
            }
        }
        if (stage.isEmpty()) {
            throw new IllegalStateException("deploy/Dockerfile has no stage " + STAGE);
        }
        return new ImageFromDockerfile("nexura-vips-test:" + digest(stage.toString()), false)
                .withFileFromString("Dockerfile", stage.toString());
    }

    private static String digest(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
