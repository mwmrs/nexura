package de.mwmrs.nexura.core.testing;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Starts Garage with the shipped single-node configuration ({@code deploy/garage.toml.example})
 * and sets it up like {@code deploy/scripts/garage-init.sh}: bucket {@code media} and a key that
 * may only read and write this bucket. Points {@code nexura.media.s3.*} at it.
 */
public class GarageTestResource implements QuarkusTestResourceLifecycleManager {

    // Keep in sync with deploy/compose.yaml
    static final DockerImageName IMAGE = DockerImageName.parse(
            "dxflrs/garage:v2.5.0@sha256:677e5b758e4425a325b811c425c026bf35a4bf42f7ddbaa773de3f4fd779a5a5");

    public static final String BUCKET = "media";
    private static final int S3_PORT = 3900;
    private static final int ADMIN_PORT = 3903;

    private GenericContainer<?> container;

    @Override
    public Map<String, String> start() {
        String accessKey = "GK" + hex(12);
        String secretKey = hex(32);
        container = new GenericContainer<>(IMAGE)
                .withCommand("/garage", "server", "--single-node")
                .withCopyFileToContainer(MountableFile.forHostPath(Repository.file("deploy/garage.toml.example")),
                        "/etc/garage.toml")
                .withCopyToContainer(Transferable.of(hex(32), 0600), "/run/secrets/garage_rpc_secret")
                .withCopyToContainer(Transferable.of(hex(32), 0600), "/run/secrets/garage_admin_token")
                .withTmpFs(Map.of("/var/lib/garage", "rw"))
                .withExposedPorts(S3_PORT, ADMIN_PORT)
                .waitingFor(Wait.forHttp("/health").forPort(ADMIN_PORT).forStatusCode(200));
        container.start();

        garage("bucket", "create", BUCKET);
        garage("key", "import", "--yes", "-n", "nexura-app", accessKey, secretKey);
        garage("bucket", "allow", "--read", "--write", BUCKET, "--key", "nexura-app");
        return Map.of(
                "nexura.media.s3.endpoint", "http://" + container.getHost() + ":" + container.getMappedPort(S3_PORT),
                "nexura.media.s3.access-key", accessKey,
                "nexura.media.s3.secret-key", secretKey);
    }

    @Override
    public void stop() {
        if (container != null) {
            container.stop();
        }
    }

    private void garage(String... args) {
        try {
            String[] command = List.of(List.of("/garage"), List.of(args)).stream()
                    .flatMap(List::stream).toArray(String[]::new);
            ExecResult result = container.execInContainer(command);
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("garage " + String.join(" ", args) + ": " + result.getStderr());
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String hex(int bytes) {
        byte[] random = new byte[bytes];
        new SecureRandom().nextBytes(random);
        return HexFormat.of().formatHex(random);
    }
}
