# mock-pg 를 나스 같은 저사양 상시 구동 환경에 올리기 위한 이미지.
# 빌드 머신(예: Apple Silicon)과 실행 머신(나스, x86_64)의 아키텍처가 다르므로
# 반드시 대상 플랫폼을 지정해 빌드한다:
#
#   docker build --platform linux/amd64 -f mock-pg/Dockerfile -t paylab/mock-pg .
#
# 빌드까지 컨테이너 안에서 끝내므로 로컬에 JDK 가 없어도 된다.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
# 래퍼와 빌드 스크립트를 먼저 복사해 의존성 해석 결과를 레이어 캐시에 남긴다
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY mock-pg/build.gradle.kts mock-pg/
RUN ./gradlew --no-daemon :mock-pg:dependencies > /dev/null 2>&1 || true
COPY mock-pg/src mock-pg/src
RUN ./gradlew --no-daemon :mock-pg:bootJar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/mock-pg/build/libs/*.jar app.jar

# 컨테이너 메모리 한도를 JVM 이 인식하게 두고 그 안에서 비율로 힙을 잡는다.
# 힙이 작을 때는 SerialGC 가 G1 보다 상주 메모리와 시작 시간 모두 유리하다.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -XX:MaxMetaspaceSize=128m -Xss512k"

EXPOSE 8090
HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
    CMD wget -q -O /dev/null http://localhost:8090/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
