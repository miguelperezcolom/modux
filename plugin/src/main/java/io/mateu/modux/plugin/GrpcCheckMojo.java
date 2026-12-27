package io.mateu.modux.plugin;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.io.File;
import java.io.IOException;

/** Compare two generated docs/grpc directories with the append-only release policy. */
@Mojo(name = "grpc-check", requiresProject = false, threadSafe = true)
public class GrpcCheckMojo extends AbstractMojo {
    @Parameter(property = "modux.grpc.baseline", required = true)
    File baseline;

    @Parameter(property = "modux.grpc.current", required = true)
    File current;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            var issues = GrpcCompatibility.compare(baseline.toPath(), current.toPath());
            if (!issues.isEmpty()) throw new MojoFailureException(String.join("\n", issues));
            getLog().info("gRPC contracts are append-only");
        } catch (IOException e) {
            throw new MojoExecutionException("Cannot check gRPC contracts: " + e.getMessage(), e);
        }
    }
}
