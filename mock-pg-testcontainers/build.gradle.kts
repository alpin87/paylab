plugins {
    `java-library`
}

dependencies {
    // 1.21.4 미만은 Docker Engine 29 의 MinAPIVersion(1.44)에 걸려 데몬을 못 찾는다 —
    // 1.21.4 가 API 버전 핑·폴백을 넣은 수정 릴리스다. 내리지 말 것.
    api("org.testcontainers:testcontainers:1.21.4")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.26.3")
    testRuntimeOnly("org.slf4j:slf4j-simple:2.0.16")
}

// 테스트는 mock-pg 부트 jar 로 이미지를 즉석 빌드한다 — jar 경로를 시스템 프로퍼티로 전달
tasks.test {
    dependsOn(":mock-pg:bootJar")
    systemProperty(
        "mockpg.jar",
        project(":mock-pg").layout.buildDirectory.file("libs/mock-pg-0.1.0-SNAPSHOT.jar").get().asFile.absolutePath
    )
}
