# 1단계: 빌드 (Gradle 래퍼로 실행용 jar 만들기)
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace
COPY gradlew build.gradle settings.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew --version --no-daemon
COPY src ./src
RUN ./gradlew bootJar --no-daemon -x test

# 2단계: 실행 (JRE만, root가 아닌 사용자 uid 10001)
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app \
    && mkdir -p /app/data && chown app:app /app/data
WORKDIR /app
COPY --from=build /workspace/build/libs/app.jar app.jar
USER app
# H2 DB 파일과 관리자 비밀번호 파일이 /app/data 에 생긴다 (서버의 /opt/hwatu/data 를 연결)
VOLUME /app/data
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
