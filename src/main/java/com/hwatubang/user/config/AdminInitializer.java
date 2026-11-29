package com.hwatubang.user.config;

import com.hwatubang.user.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 서버가 켜질 때 관리자 계정을 준비한다.
 * 아이디: hwatu.admin.username (기본 admin)
 * 비밀번호: hwatu.admin.password 또는 환경 변수 HWATU_ADMIN_PASSWORD.
 * 비밀번호를 정하지 않으면 처음 만들 때만 임의 비밀번호를 정해 서버 로그에 한 번 보여 준다.
 */
@Component
public class AdminInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminInitializer.class);

    private final UserService users;
    private final String username;
    private final String password;

    public AdminInitializer(UserService users,
                            @Value("${hwatu.admin.username:admin}") String username,
                            @Value("${hwatu.admin.password:${HWATU_ADMIN_PASSWORD:}}") String password) {
        this.users = users;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        String generated = users.ensureAdmin(username, password);
        if (generated != null) {
            Path file = Path.of("data", "admin-password.txt").toAbsolutePath();
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "아이디: " + username + "\n비밀번호: " + generated
                        + "\n\n로그인한 뒤 '비밀번호 변경'으로 바꾸고 이 파일은 지우세요.\n");
            } catch (IOException e) {
                log.warn("관리자 비밀번호 파일을 쓰지 못했습니다: {}", e.getMessage());
            }
            log.warn("""

                    ==================== 관리자 계정을 만들었습니다 ====================
                      아이디:   {}
                      비밀번호: {}
                      같은 내용을 {} 에도 적어 두었습니다.
                      로그인한 뒤 '비밀번호 변경'으로 바꾸고 그 파일은 지우세요.
                      직접 정하려면 환경 변수 HWATU_ADMIN_PASSWORD 를 지정하고 서버를 다시 켜세요.
                    ===================================================================""", username, generated, file);
        } else {
            log.info("관리자 계정 준비됨: {}", username);
        }
    }
}
