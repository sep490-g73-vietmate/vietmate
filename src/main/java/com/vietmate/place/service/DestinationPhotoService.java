package com.vietmate.place.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds a landscape photo of a destination (province, city or well-known place) for trip covers.
 * The photo comes once from the Wikipedia page summary of the destination (Vietnamese first, then English),
 * is kept in {storage root}/covers and served from there afterwards. Destinations without a photo are
 * remembered for six hours so that pages never wait on the same failed lookup twice.
 */
@Service
public class DestinationPhotoService {

    private static final Logger log = LoggerFactory.getLogger(DestinationPhotoService.class);
    private static final long MISS_TTL_MS = 6 * 60 * 60 * 1000L;
    private static final int MAX_BYTES = 3 * 1024 * 1024;
    private static final List<String> WIKIS = List.of("https://vi.wikipedia.org", "https://en.wikipedia.org");
    /** Common short names whose page title differs. */
    private static final Map<String, String> ALIASES = Map.of(
            "sapa", "Sa Pa", "sa pa", "Sa Pa", "hcm", "Thành phố Hồ Chí Minh", "sài gòn", "Thành phố Hồ Chí Minh",
            "hồ chí minh", "Thành phố Hồ Chí Minh", "huế", "Huế", "phú quốc", "Phú Quốc",
            "hạ long", "Vịnh Hạ Long");

    private final Path folder;
    private final RestClient http;
    private final Map<String, Long> misses = new ConcurrentHashMap<>();

    public DestinationPhotoService(@Value("${vietmate.storage.root:uploads}") String root) {
        this.folder = Path.of(root, "covers");
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(4000);
        rf.setReadTimeout(6000);
        this.http = RestClient.builder()
                .requestFactory(rf)
                .defaultHeader("User-Agent", "VietMate-student-project/1.0 (trip planner demo)")
                .build();
    }

    public Optional<byte[]> photo(String destination) {
        String name = clean(destination);
        if (name.isEmpty()) {
            return Optional.empty();
        }
        Path file = folder.resolve(key(name) + ".jpg");
        try {
            if (Files.isRegularFile(file) && Files.size(file) > 0) {
                return Optional.of(Files.readAllBytes(file));
            }
        } catch (IOException e) {
            log.debug("Cannot read cover {}: {}", file, e.getMessage());
        }
        Long missed = misses.get(name);
        if (missed != null && System.currentTimeMillis() - missed < MISS_TTL_MS) {
            return Optional.empty();
        }
        Optional<byte[]> found = lookup(name);
        if (found.isEmpty()) {
            misses.put(name, System.currentTimeMillis());
            return found;
        }
        try {
            Files.createDirectories(folder);
            Files.write(file, found.get());
        } catch (IOException e) {
            log.warn("Cannot save cover {}: {}", file, e.getMessage());
        }
        return found;
    }

    /** "Đà Nẵng – Hội An" → "Đà Nẵng"; "Sa Pa, Lào Cai" → "Sa Pa". */
    static String clean(String destination) {
        if (destination == null) {
            return "";
        }
        String s = destination.trim();
        for (String sep : new String[] {" – ", " - ", ",", "/", "+", "&", " và "}) {
            int i = s.indexOf(sep);
            if (i > 0) {
                s = s.substring(0, i).trim();
            }
        }
        s = s.replaceFirst("(?i)^(tỉnh|thành phố|tp\\.?|tp)\\s+", "").trim();
        String alias = ALIASES.get(s.toLowerCase(Locale.ROOT));
        return alias != null ? alias : (s.length() > 60 ? s.substring(0, 60) : s);
    }

    private Optional<byte[]> lookup(String name) {
        for (String wiki : WIKIS) {
            try {
                String title = Normalizer.normalize(name, Normalizer.Form.NFC).replace(' ', '_');
                URI uri = URI.create(wiki + "/api/rest_v1/page/summary/"
                        + java.net.URLEncoder.encode(title, StandardCharsets.UTF_8).replace("+", "%20"));
                @SuppressWarnings("unchecked")
                Map<String, Object> summary = http.get().uri(uri).retrieve().body(Map.class);
                String src = imageSource(summary);
                if (src == null) {
                    continue;
                }
                for (String url : List.of(src.replaceFirst("/(\\d+)px-", "/960px-"), src)) {
                    try {
                        byte[] bytes = http.get().uri(URI.create(url)).retrieve().body(byte[].class);
                        if (bytes != null && bytes.length > 1000 && bytes.length <= MAX_BYTES) {
                            return Optional.of(bytes);
                        }
                    } catch (RuntimeException e) {
                        log.debug("Photo {} not loaded: {}", url, e.getMessage());
                    }
                }
            } catch (RuntimeException e) {
                log.debug("No Wikipedia photo for '{}' on {}: {}", name, wiki, e.getMessage());
            }
        }
        return Optional.empty();
    }

    /** Prefers a JPEG thumbnail (about 960 px wide (a standard Wikimedia size)); maps, flags and SVG drawings are skipped. */
    @SuppressWarnings("unchecked")
    static String imageSource(Map<String, Object> summary) {
        if (summary == null) {
            return null;
        }
        Object thumb = summary.get("thumbnail");
        Object original = summary.get("originalimage");
        for (Object o : new Object[] {thumb, original}) {
            if (o instanceof Map<?, ?> m && m.get("source") instanceof String src) {
                String lower = src.toLowerCase(Locale.ROOT);
                boolean photo = (lower.contains(".jpg") || lower.contains(".jpeg"))
                        && !lower.contains("map") && !lower.contains("flag") && !lower.contains("locator")
                        && !lower.contains("logo") && !lower.contains("coat_of_arms");
                if (photo) {
                    return src;
                }
            }
        }
        return null;
    }

    private static String key(String name) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(name.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
