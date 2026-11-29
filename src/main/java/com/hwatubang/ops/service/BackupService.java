package com.hwatubang.ops.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * DB 백업: 매일 새벽 4시 30분(한국 시간)에 H2 데이터베이스를 data/backups/ 에 zip으로 떠 둔다.
 * 게임을 멈추지 않고 뜨며, 최근 keep 개만 남긴다. 관리자 페이지에서 바로 뜰 수도 있다.
 * (서버 디스크가 통째로 망가지는 경우는 AWS 디스크 스냅샷으로 대비한다. docs/DEPLOY.md 참고)
 */
@Service
public class BackupService {
    private static final Logger log = LoggerFactory.getLogger(BackupService.class);
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final JdbcTemplate jdbc;
    private final Path dir;
    private final int keep;

    public BackupService(JdbcTemplate jdbc,
                         @Value("${hwatu.backup.dir:data/backups}") String dir,
                         @Value("${hwatu.backup.keep:14}") int keep) {
        this.jdbc = jdbc;
        this.dir = Paths.get(dir).toAbsolutePath().normalize();
        this.keep = Math.max(1, keep);
    }

    @Scheduled(cron = "${hwatu.backup.cron:0 30 4 * * *}", zone = "Asia/Seoul")
    public void daily() {
        try {
            backupNow();
        } catch (Exception e) {
            log.error("daily DB backup failed", e);
        }
    }

    /** 지금 백업을 하나 뜨고 그 정보를 돌려준다 */
    public synchronized Map<String, Object> backupNow() throws IOException {
        Files.createDirectories(dir);
        String name = "hwatubang-" + LocalDateTime.now(ZoneId.of("Asia/Seoul")).format(NAME) + ".zip";
        Path file = dir.resolve(name);
        jdbc.execute("BACKUP TO '" + file.toString().replace("'", "''") + "'");
        log.info("DB backup written: {} ({} bytes)", file, Files.size(file));
        prune();
        return info(file);
    }

    private void prune() throws IOException {
        List<Path> all = files();
        for (int i = keep; i < all.size(); i++) Files.deleteIfExists(all.get(i));
    }

    /** 최근 것부터 */
    private List<Path> files() throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> p.getFileName().toString().matches("hwatubang-\\d{8}-\\d{6}\\.zip"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList();
        }
    }

    public List<Map<String, Object>> list() throws IOException {
        return files().stream().map(BackupService::info).toList();
    }

    public int keep() {
        return keep;
    }

    private static Map<String, Object> info(Path p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", p.getFileName().toString());
        try {
            m.put("bytes", Files.size(p));
            m.put("at", Files.getLastModifiedTime(p).toMillis());
        } catch (IOException e) {
            m.put("bytes", 0);
        }
        return m;
    }
}
