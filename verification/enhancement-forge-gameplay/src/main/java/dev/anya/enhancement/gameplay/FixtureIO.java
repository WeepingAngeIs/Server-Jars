package dev.anya.enhancement.gameplay;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

final class FixtureIO {
    static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    static final String PHASE = System.getProperty("enhancementforge.gameplayPhase");
    static final Path OUT = Path.of(System.getProperty("enhancementforge.gameplayDir"));
    static final Path CHECKPOINT = Path.of(System.getProperty("enhancementforge.checkpointPath"));
    static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static void write(Path path, Object value) throws Exception {
        Files.createDirectories(path.getParent());
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(temp, JSON.toJson(value) + "\n");
        Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
    static JsonObject read(Path path) throws Exception {
        return Files.isRegularFile(path) ? JSON.fromJson(Files.readString(path), JsonObject.class) : new JsonObject();
    }
    static String text(JsonObject object, String key) {
        return object.has(key) ? object.get(key).getAsString() : "";
    }
    static String hash(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    static Map<String, String> provenance() {
        return Map.of("runId", System.getenv("GITHUB_RUN_ID"), "runAttempt", System.getenv("GITHUB_RUN_ATTEMPT"),
                "harnessCommit", System.getenv("GITHUB_SHA"), "candidateSourceCommit", "61bc53697fb25a9907040115037981438b69522f",
                "candidateRunId", "46534826416", "phase", PHASE);
    }
}
