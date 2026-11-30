package dev.anya.enhancement.verification;

import dev.anya.enhancement.EnhancementForge;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.SharedConstants;
import net.neoforged.fml.ModList;

/**
 * Identical prerequisite in the two isolated, non-shipping verification source sets.
 * The production mod must be loaded from the expected physical JAR, never main output directories.
 */
final class VerificationRuntimeIdentity {
    private static final String MOD_ID = "enhancementforge";
    private static final String MOD_VERSION = "0.1.0";
    private static final String MINECRAFT_VERSION = "1.21.1";
    private static final String NEOFORGE_VERSION = "21.1.249";
    private static final String JAVA_RUNTIME_VERSION = "21.0.13.1+2-LTS";
    private static final String MAIN_CLASS_RESOURCE = "/dev/anya/enhancement/EnhancementForge.class";
    private static final String LANGUAGE_RESOURCE = "/assets/enhancementforge/lang/en_us.json";

    private VerificationRuntimeIdentity() {}

    static void verify(Map<String, Object> report, boolean visual) throws Exception {
        report.put("status", "CHECKING");
        report.put("capturedAt", Instant.now().toString());
        try {
            String stage = requiredProperty("enhancementforge.runtimeVariant");
            report.put("stage", stage);
            require(visual ? stage.equals("visual") : stage.equals("baseline") || stage.equals("apotheosis"),
                    "Unexpected verification runtime variant: " + stage);

            Map<String, String> versions = new TreeMap<>();
            for (var info : ModList.get().getMods()) versions.put(info.getModId(), info.getVersion().toString());
            report.put("loadedModVersions", versions);
            report.put("minecraftVersion", SharedConstants.getCurrentVersion().getName());
            report.put("minecraftModVersion", versions.getOrDefault("minecraft", ""));
            report.put("neoForgeVersion", versions.getOrDefault("neoforge", ""));
            boolean apotheosisLoaded = versions.containsKey("apotheosis");
            report.put("apotheosisLoaded", apotheosisLoaded);
            report.put("apotheosisVersion", versions.getOrDefault("apotheosis", ""));
            report.put("apothicEnchantingLoaded", versions.containsKey("apothic_enchanting"));
            report.put("apothicEnchantingVersion", versions.getOrDefault("apothic_enchanting", ""));

            Runtime.Version runtime = Runtime.version();
            report.put("javaFeature", runtime.feature());
            report.put("javaVersionNumbers", runtime.version());
            report.put("javaBuild", runtime.build().orElse(-1));
            report.put("runtimeVersion", runtime.toString());
            report.put("javaVersion", System.getProperty("java.version", ""));
            report.put("javaRuntimeVersion", System.getProperty("java.runtime.version", ""));
            report.put("javaVendor", System.getProperty("java.vendor", ""));
            report.put("javaVmVendor", System.getProperty("java.vm.vendor", ""));
            report.put("javaVmName", System.getProperty("java.vm.name", ""));
            report.put("javaVmVersion", System.getProperty("java.vm.version", ""));
            report.put("githubRunId", System.getenv().getOrDefault("GITHUB_RUN_ID", ""));
            report.put("githubCommit", System.getenv().getOrDefault("GITHUB_SHA", ""));
            report.put("githubRepository", System.getenv().getOrDefault("GITHUB_REPOSITORY", ""));

            Map<String, Object> jarReport = new LinkedHashMap<>();
            report.put("productionJar", jarReport);
            String expectedPathText = requiredProperty("enhancementforge.expectedJarPath");
            String expectedSha256 = requiredProperty("enhancementforge.expectedJarSha256").toLowerCase(java.util.Locale.ROOT);
            String expectedModVersion = requiredProperty("enhancementforge.expectedModVersion");
            jarReport.put("expectedPath", expectedPathText);
            jarReport.put("expectedSha256", expectedSha256);
            jarReport.put("expectedModVersion", expectedModVersion);
            require(expectedSha256.matches("[0-9a-f]{64}"), "Expected production JAR SHA-256 must contain exactly 64 hexadecimal characters");

            var main = ModList.get().getModContainerById(MOD_ID)
                    .orElseThrow(() -> new AssertionError("Production enhancementforge mod is not loaded"));
            var info = main.getModInfo();
            jarReport.put("modId", info.getModId());
            jarReport.put("modVersion", info.getVersion().toString());
            require(info.getOwningFile() != null && info.getOwningFile().getFile() != null,
                    "Production mod has no owning file");
            Path owningPath = info.getOwningFile().getFile().getFilePath().toAbsolutePath().normalize();
            Path expectedPath = Path.of(expectedPathText);
            require(expectedPath.isAbsolute(), "Expected production JAR path must be absolute");
            expectedPath = expectedPath.normalize();
            jarReport.put("path", owningPath.toString());
            jarReport.put("filename", owningPath.getFileName().toString());
            boolean regularJar = Files.isRegularFile(owningPath)
                    && owningPath.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".jar");
            jarReport.put("regularJar", regularJar);
            require(regularJar, "Production owning file must be a regular .jar, not a classes/resources directory: " + owningPath);
            require(Files.isRegularFile(expectedPath), "Expected production JAR is missing or is not a regular file: " + expectedPath);
            Path actualRealPath = owningPath.toRealPath();
            Path expectedRealPath = expectedPath.toRealPath();
            jarReport.put("realPath", actualRealPath.toString());
            jarReport.put("expectedRealPath", expectedRealPath.toString());
            boolean sameFile = Files.isSameFile(actualRealPath, expectedRealPath);
            jarReport.put("pathMatchesExpected", sameFile);
            jarReport.put("bytes", Files.size(actualRealPath));
            String sha256 = sha256(Files.readAllBytes(actualRealPath));
            jarReport.put("sha256", sha256);
            jarReport.put("sha256MatchesExpected", sha256.equals(expectedSha256));

            var codeSource = EnhancementForge.class.getProtectionDomain().getCodeSource();
            URL codeSourceUrl = codeSource == null ? null : codeSource.getLocation();
            jarReport.put("classCodeSourceUrl", codeSourceUrl == null ? "" : codeSourceUrl.toExternalForm());
            URL classResource = EnhancementForge.class.getResource(MAIN_CLASS_RESOURCE);
            URL languageResource = EnhancementForge.class.getResource(LANGUAGE_RESOURCE);
            jarReport.put("classResourceUrl", classResource == null ? "" : classResource.toExternalForm());
            jarReport.put("languageResourceUrl", languageResource == null ? "" : languageResource.toExternalForm());

            require(sameFile, "Loaded production JAR path differs from the exact expected launch artifact");
            require(sha256.equals(expectedSha256), "Loaded production JAR SHA-256 differs from the expected artifact");
            require(MOD_VERSION.equals(expectedModVersion) && MOD_VERSION.equals(info.getVersion().toString()),
                    "Production mod version must remain " + MOD_VERSION);
            // Union-file-system URLs are normal under FML. A plain file URL must still identify the same JAR.
            if (codeSourceUrl != null && codeSourceUrl.getProtocol().equals("file")) {
                Path sourcePath = Path.of(codeSourceUrl.toURI());
                require(Files.isRegularFile(sourcePath) && Files.isSameFile(sourcePath, actualRealPath),
                        "Production class code source is not the verified physical JAR: " + codeSourceUrl);
            }
            try (ZipFile jar = new ZipFile(actualRealPath.toFile())) {
                compareLoadedResource(jar, MAIN_CLASS_RESOURCE, "class", jarReport);
                compareLoadedResource(jar, LANGUAGE_RESOURCE, "language", jarReport);
            }

            require(MINECRAFT_VERSION.equals(report.get("minecraftVersion"))
                            && MINECRAFT_VERSION.equals(report.get("minecraftModVersion")),
                    "Expected exact Minecraft " + MINECRAFT_VERSION);
            require(NEOFORGE_VERSION.equals(report.get("neoForgeVersion")),
                    "Expected exact NeoForge " + NEOFORGE_VERSION);
            require(runtime.feature() == 21 && runtime.version().equals(List.of(21, 0, 13, 1)) && runtime.build().orElse(-1) == 2,
                    "Expected Java numeric version 21.0.13.1 build 2");
            require(JAVA_RUNTIME_VERSION.equals(report.get("javaRuntimeVersion")),
                    "Expected exact java.runtime.version " + JAVA_RUNTIME_VERSION);
            // The hosted vendor is observed and reported; the user's live vendor was not supplied.
            if (stage.equals("baseline")) {
                require(!apotheosisLoaded && !versions.containsKey("apothic_enchanting"),
                        "Baseline runtime unexpectedly includes Apotheosis/Apothic Enchanting");
            }
            if (stage.equals("apotheosis")) {
                require(apotheosisLoaded && versions.containsKey("apothic_enchanting"),
                        "Apotheosis compatibility runtime is missing its actual mods");
            }
            if (apotheosisLoaded) {
                String version = versions.get("apotheosis");
                require(version.equals("8.9.0") || version.equals("1.21.1-8.9.0"),
                        "Expected actual Apotheosis 8.9.0; got " + version);
            }
            report.put("status", "PASS");
        } catch (Exception | Error failure) {
            report.put("status", "FAIL");
            report.put("failure", failure.toString());
            throw failure;
        }
    }

    private static void compareLoadedResource(ZipFile jar, String resource, String label,
            Map<String, Object> report) throws Exception {
        ZipEntry entry = jar.getEntry(resource.substring(1));
        require(entry != null, "Production JAR lacks resource " + resource);
        try (InputStream loaded = EnhancementForge.class.getResourceAsStream(resource);
             InputStream packaged = jar.getInputStream(entry)) {
            require(loaded != null, "Loaded production resource is unavailable: " + resource);
            byte[] loadedBytes = loaded.readAllBytes();
            byte[] packagedBytes = packaged.readAllBytes();
            boolean matches = Arrays.equals(loadedBytes, packagedBytes);
            report.put(label + "ResourceMatchesJar", matches);
            report.put(label + "ResourceSha256", sha256(loadedBytes));
            require(matches, "Loaded production " + label + " resource differs from the verified JAR entry");
        }
    }

    private static String requiredProperty(String key) {
        String value = System.getProperty(key, "").trim();
        require(!value.isEmpty(), "Missing required verification property: " + key);
        return value;
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
