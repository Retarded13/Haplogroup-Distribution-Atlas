package haploearth.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.time.Duration;

public final class AadrSourceClient {
    public static final String DATASET_API = "https://dataverse.harvard.edu/api/datasets/:persistentId/?persistentId=doi:10.7910/DVN/FFIDCW";
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public AadrFile latestAnnotation() throws IOException, InterruptedException {
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create(DATASET_API)).timeout(Duration.ofSeconds(30)).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) throw new IOException("API Dataverse вернул HTTP " + response.statusCode());
        JsonNode files = mapper.readTree(response.body()).path("data").path("latestVersion").path("files");
        for (JsonNode file : files) {
            JsonNode data = file.path("dataFile");
            String filename = data.path("filename").asText("");
            String normalized = filename.toLowerCase(Locale.ROOT);
            if (file.path("restricted").asBoolean() || !normalized.endsWith(".anno")
                    || !normalized.contains("1240k") || !normalized.contains("pub")
                    || !filename.matches("[A-Za-z0-9._-]+")) continue;
            AadrFile candidate = new AadrFile(data.path("id").asLong(), filename, data.path("filesize").asLong(), data.path("md5").asText(""));
            if (candidate.id() > 0) return candidate;
        }
        throw new IOException("В текущем выпуске AADR не найден публичный файл 1240K .anno");
    }

    public Path download(AadrFile file, Path target) throws IOException, InterruptedException {
        Files.createDirectories(target.toAbsolutePath().getParent());
        if (Files.isRegularFile(target) && (file.sizeBytes() <= 0 || Files.size(target) == file.sizeBytes())
                && matchesMd5(target, file.md5())) return target;
        Path temporary = Files.createTempFile(target.toAbsolutePath().getParent(), "aadr-", ".part");
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://dataverse.harvard.edu/api/access/datafile/" + file.id()))
                    .timeout(Duration.ofMinutes(5)).GET().build();
            HttpResponse<Path> response = client.send(request, HttpResponse.BodyHandlers.ofFile(temporary));
            if (response.statusCode() / 100 != 2) throw new IOException("Загрузка из Dataverse вернула HTTP " + response.statusCode());
            if (file.sizeBytes() > 0 && Files.size(temporary) != file.sizeBytes()) {
                throw new IOException("Размер загруженной аннотации не совпадает с метаданными Dataverse");
            }
            if (!matchesMd5(temporary, file.md5())) throw new IOException("Контрольная сумма аннотации не совпадает с метаданными Dataverse");
            try {
                return Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                return Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static boolean matchesMd5(Path file, String expected) throws IOException {
        if (expected == null || expected.isBlank()) return Files.isRegularFile(file);
        try (var input = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) >= 0) digest.update(buffer, 0, read);
            return HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(expected);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("MD5 is required by the Dataverse file metadata", impossible);
        }
    }

    public record AadrFile(long id, String fileName, long sizeBytes, String md5) { }
}
