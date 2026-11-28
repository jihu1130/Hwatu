package com.hwatubang.social;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 친구 요청·수락·끊기, 프로필 꾸미기 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:social;DB_CLOSE_DELAY=-1",
        "hwatu.admin.password=test-only-password"
})
class SocialApiTest {
    @Autowired
    TestRestTemplate http;

    record Who(HttpHeaders h, long id, String nick) {}

    @SuppressWarnings("unchecked")
    private Who guest() {
        ResponseEntity<Map> r = http.postForEntity("/api/auth/guest", null, Map.class);
        HttpHeaders h = new HttpHeaders();
        h.add(HttpHeaders.COOKIE, r.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";")[0]);
        h.setContentType(MediaType.APPLICATION_JSON);
        return new Who(h, ((Number) r.getBody().get("id")).longValue(), (String) r.getBody().get("nickname"));
    }

    @SuppressWarnings("unchecked")
    private <T> T call(Who w, HttpMethod m, String url, Object body, Class<T> type, int status) {
        ResponseEntity<T> r = http.exchange(url, m, new HttpEntity<>(body, w.h()), type);
        assertThat(r.getStatusCode().value()).as(url).isEqualTo(status);
        return r.getBody();
    }

    @Test
    @SuppressWarnings("unchecked")
    void 친구_요청_수락_끊기() {
        Who a = guest(), b = guest();
        // 닉네임으로 찾기
        List<Map<String, Object>> found = call(a, HttpMethod.GET, "/api/friends/search?q=" + b.nick(), null, List.class, 200);
        assertThat(found).anyMatch(x -> ((Number) x.get("id")).longValue() == b.id());
        // 요청 → 받은 쪽 목록에 보임
        Map<String, Object> r = call(a, HttpMethod.POST, "/api/friends", Map.of("userId", b.id()), Map.class, 200);
        assertThat(r.get("friend")).isEqualTo(false);
        call(a, HttpMethod.POST, "/api/friends", Map.of("userId", b.id()), String.class, 400); // 두 번은 안 됨
        Map<String, Object> bl = call(b, HttpMethod.GET, "/api/friends", null, Map.class, 200);
        assertThat((List<?>) bl.get("incoming")).hasSize(1);
        // 수락 → 서로 친구
        call(b, HttpMethod.POST, "/api/friends/" + a.id() + "/accept", null, Map.class, 200);
        Map<String, Object> al = call(a, HttpMethod.GET, "/api/friends", null, Map.class, 200);
        assertThat((List<?>) al.get("friends")).hasSize(1);
        Map<String, Object> card = call(a, HttpMethod.GET, "/api/users/" + b.id() + "/profile", null, Map.class, 200);
        assertThat(card.get("relation")).isEqualTo("friend");
        // 끊기
        call(b, HttpMethod.DELETE, "/api/friends/" + a.id(), null, Map.class, 200);
        assertThat((List<?>) call(a, HttpMethod.GET, "/api/friends", null, Map.class, 200).get("friends")).isEmpty();
        // 서로 요청하면 바로 친구
        call(a, HttpMethod.POST, "/api/friends", Map.of("userId", b.id()), Map.class, 200);
        Map<String, Object> now = call(b, HttpMethod.POST, "/api/friends", Map.of("userId", a.id()), Map.class, 200);
        assertThat(now.get("friend")).isEqualTo(true);
        // 자기 자신은 안 됨
        call(a, HttpMethod.POST, "/api/friends", Map.of("userId", a.id()), String.class, 400);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 프로필_꾸미기() {
        Who a = guest();
        Map<String, Object> me = call(a, HttpMethod.PUT, "/api/me/profile", Map.of("avatar", "🦄", "frame", "jade", "bio", "  고스톱은   쓰리고부터!  "), Map.class, 200);
        assertThat(me.get("avatar")).isEqualTo("🦄");
        assertThat(me.get("frame")).isEqualTo("jade");
        assertThat(me.get("bio")).isEqualTo("고스톱은 쓰리고부터!");
        // 업적이 없으면 잠긴 아바타·테두리는 못 고른다
        call(a, HttpMethod.PUT, "/api/me/profile", Map.of("avatar", "👑"), String.class, 400);
        call(a, HttpMethod.PUT, "/api/me/profile", Map.of("frame", "gold"), String.class, 400);
        call(a, HttpMethod.PUT, "/api/me/profile", Map.of("avatar", "💩"), String.class, 400);
        call(a, HttpMethod.PUT, "/api/me/profile", Map.of("bio", "가".repeat(31)), String.class, 400);
        // 테두리 없애기
        me = call(a, HttpMethod.PUT, "/api/me/profile", Map.of("frame", "none"), Map.class, 200);
        assertThat(me.get("frame")).isNull();
        Map<String, Object> opts = call(a, HttpMethod.GET, "/api/profile/options", null, Map.class, 200);
        assertThat((List<?>) opts.get("frames")).hasSize(8);
    }
}
