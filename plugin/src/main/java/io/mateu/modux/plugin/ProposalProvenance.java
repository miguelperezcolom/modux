package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

/** Review evidence for a portable suggestion. No source, model text or command arguments are copied here. */
record ProposalProvenance(int version, String createdAt, String service, String profile, String operation, String hook,
                          String modelSha256, String operationSha256, String scaffoldSha256, String proposalSha256) {

    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    // Regeneration can serialize Map.of entries in a different order. Array order still matters.
    static String fingerprint(JsonNode node) throws IOException {
        return hash(JSON.writeValueAsBytes(JSON.convertValue(node, Object.class)));
    }

    private static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static void save(Path file, String modelHash, String service, String profile, JsonNode op, String relative,
                     String scaffold, String answer) throws IOException {
        var record = new ProposalProvenance(1, Instant.now().toString(), service, profile, op.required("name").asText(),
                relative, modelHash, fingerprint(op), hash(scaffold.getBytes(StandardCharsets.UTF_8)),
                hash(answer.getBytes(StandardCharsets.UTF_8)));
        Files.writeString(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(record) + "\n",
                StandardOpenOption.CREATE_NEW);
    }

    static String issue(Path file, Path proposal, String modelHash, String service, String profile, JsonNode op,
                        String relative, Path stub, Path hook) throws IOException {
        if (!Files.isRegularFile(proposal)) return "missing proposal text";
        if (!Files.isRegularFile(file)) return "missing provenance";
        ProposalProvenance saved;
        try {
            saved = JSON.readValue(file.toFile(), ProposalProvenance.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return "invalid provenance";
        }
        if (saved == null || saved.version != 1 || saved.createdAt == null) return "unknown provenance format";
        if (!service.equals(saved.service) || !profile.equals(saved.profile)
                || !op.required("name").asText().equals(saved.operation) || !relative.equals(saved.hook))
            return "hook identity changed";
        if (!fingerprint(op).equals(saved.operationSha256)) return "operation contract or intent changed";
        if (!modelHash.equals(saved.modelSha256)) return "generated service model changed";
        if (!Files.isRegularFile(stub) || !hash(Files.readAllBytes(stub)).equals(saved.scaffoldSha256))
            return "scaffold missing or changed";
        if (!Files.isRegularFile(hook) || Files.mismatch(hook, stub) != -1) return "owned hook missing or changed";
        if (!hash(Files.readAllBytes(proposal)).equals(saved.proposalSha256)) return "proposal text edited";
        return null;
    }
}
