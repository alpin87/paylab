package dev.paylab.mockpg.testcontainers;

import java.nio.file.Path;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;

// mock-pg 를 한 줄로 띄운다: try (var mockPg = new MockPgContainer()) { mockPg.start(); }
// 레지스트리 이미지에 기대지 않고 부트 jar 에서 즉석으로 이미지를 빌드한다 —
// jar 경로는 mockpg.jar 시스템 프로퍼티 (기본값: 이 저장소의 mock-pg 빌드 산출물 경로).
public class MockPgContainer extends GenericContainer<MockPgContainer> {

    public static final int PORT = 8090;

    public MockPgContainer() {
        this(Path.of(System.getProperty(
                "mockpg.jar", "mock-pg/build/libs/mock-pg-0.1.0-SNAPSHOT.jar")));
    }

    public MockPgContainer(Path bootJar) {
        super(imageFrom(bootJar));
        withExposedPorts(PORT);
        // 인증 없는 조회가 401 을 돌려주면 앱과 필터가 살아 있다는 뜻 — 준비 완료 판정
        waitingFor(Wait.forHttp("/v1/payments/readiness-probe").forPort(PORT).forStatusCode(401));
    }

    private static ImageFromDockerfile imageFrom(Path bootJar) {
        return new ImageFromDockerfile("paylab/mock-pg", false)
                .withFileFromPath("app.jar", bootJar)
                .withDockerfileFromBuilder(builder -> builder
                        .from("eclipse-temurin:21-jre")
                        .copy("app.jar", "/app.jar")
                        .expose(PORT)
                        .entryPoint("java", "-jar", "/app.jar")
                        .build());
    }

    public String baseUrl() {
        return "http://" + getHost() + ":" + getMappedPort(PORT);
    }
}
