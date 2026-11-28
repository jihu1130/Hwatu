package com.hwatubang.ops;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 파일 DB로 띄워서: 관리자 백업, 순위·업적 API */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BackupAndApiTest {
    @TempDir
    static Path tmp;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> "jdbc:h2:file:" + tmp.resolve("db").toString().replace('\\', '/'));
        r.add("hwatu.backup.dir", () -> tmp.resolve("backups").toString());
        r.add("hwatu.backup.keep", () -> "2");
        r.add("hwatu.admin.password", () -> "test-only-password");
    }

    @Autowired
    TestRestTemplate http;

    private HttpHeaders login(String user, String pw) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> r = http.postForEntity("/api/auth/login",
                new HttpEntity<>(Map.of("username", user, "password", pw), h), String.class);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        HttpHeaders c = new HttpHeaders();
        c.add(HttpHeaders.COOKIE, r.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";")[0]);
        return c;
    }

    @Test
    @SuppressWarnings("unchecked")
    void 관리자가_백업을_뜨고_오래된_것은_지운다() throws Exception {
        HttpHeaders admin = login("admin", "test-only-password");
        for (int i = 0; i < 3; i++) {
            ResponseEntity<Map> r = http.exchange("/api/admin/backups", HttpMethod.POST, new HttpEntity<>(admin), Map.class);
            assertThat(r.getStatusCode().value()).isEqualTo(200);
            Thread.sleep(1100); // 파일 이름이 초 단위라서
        }
        Map<String, Object> list = http.exchange("/api/admin/backups", HttpMethod.GET, new HttpEntity<>(admin), Map.class).getBody();
        assertThat((List<?>) list.get("items")).hasSize(2);
        try (var s = Files.list(tmp.resolve("backups"))) {
            List<Path> files = s.toList();
            assertThat(files).hasSize(2);
            assertThat(Files.size(files.get(0))).isGreaterThan(100);
        }
        // 관리자가 아니면 막힌다
        HttpHeaders guest = new HttpHeaders();
        ResponseEntity<String> g = http.postForEntity("/api/auth/guest", null, String.class);
        guest.add(HttpHeaders.COOKIE, g.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";")[0]);
        assertThat(http.exchange("/api/admin/backups", HttpMethod.POST, new HttpEntity<>(guest), String.class)
                .getStatusCode().value()).isEqualTo(403);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 순위와_업적_API() {
        Map<String, Object> rk = http.getForObject("/api/rankings", Map.class);
        assertThat(rk).containsKeys("weekly", "winrate", "best", "minGames");

        HttpHeaders guest = new HttpHeaders();
        ResponseEntity<String> g = http.postForEntity("/api/auth/guest", null, String.class);
        guest.add(HttpHeaders.COOKIE, g.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";")[0]);
        Map<String, Object> a = http.exchange("/api/me/achievements", HttpMethod.GET, new HttpEntity<>(guest), Map.class).getBody();
        assertThat((List<?>) a.get("items")).hasSize(15);
        // 얻지 않은 업적은 칭호로 달 수 없다
        HttpHeaders json = new HttpHeaders();
        json.putAll(guest);
        json.setContentType(MediaType.APPLICATION_JSON);
        assertThat(http.exchange("/api/me/title", HttpMethod.PUT, new HttpEntity<>(Map.of("code", "ogwang"), json), String.class)
                .getStatusCode().value()).isEqualTo(400);
    }
}
