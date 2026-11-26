package com.hwatubang;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** 서버가 뜨고 상태 확인 주소와 첫 화면이 응답하는지 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:test;DB_CLOSE_DELAY=-1",
        "hwatu.admin.password=test-only-password"
})
class HwatuApplicationTest {
    @Autowired
    TestRestTemplate http;

    @Test
    void 상태_확인과_첫_화면() {
        assertThat(http.getForEntity("/actuator/health", String.class).getBody()).contains("UP");
        assertThat(http.getForEntity("/", String.class).getBody()).contains("화투방");
        assertThat(http.getForEntity("/api/me", String.class).getStatusCode().value()).isEqualTo(401);
    }
}
