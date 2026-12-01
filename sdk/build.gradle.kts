plugins {
    `java-library`
    jacoco
    alias(libs.plugins.vanniktech.publish)
}

mavenPublishing {
    publishToMavenCentral()
    // CI(release.yml)는 키를 주므로 서명한다. 로컬(publishToMavenLocal)은 키 없이도 확인할 수 있게 둔다
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }
    coordinates(group.toString(), "kr-admin-codes-sdk", version.toString())
    pom {
        name = "kr-admin-codes SDK"
        description = "대한민국 행정동·법정동 코드 조회·변환 SDK. 스냅샷을 내장하고 실행 중에 스스로 갱신한다. " +
            "내장 데이터는 행정안전부 원천을 가공한 것으로 MIT가 아니다(NOTICE 참고)"
        url = "https://github.com/now-start/kr-admin-codes"
        licenses {
            license {
                name = "MIT License"
                url = "https://opensource.org/licenses/MIT"
                distribution = "repo"
            }
        }
        developers {
            developer {
                id = "now-start"
                name = "Seongho Mun"
                url = "https://github.com/now-start"
            }
        }
        scm {
            url = "https://github.com/now-start/kr-admin-codes"
            connection = "scm:git:https://github.com/now-start/kr-admin-codes.git"
            developerConnection = "scm:git:ssh://git@github.com/now-start/kr-admin-codes.git"
        }
    }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

dependencies {
    // 반환 타입이 model의 record라서 api로 노출한다. 그 외 런타임 의존성은 없다.
    api(project(":model"))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj.core)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// 레포의 data/v1이 곧 스냅샷이다. 빌드할 때 그대로 jar에 넣는다.
val snapshotDir = rootProject.layout.projectDirectory.dir("data/v1")

tasks.processResources {
    from(snapshotDir) {
        include("meta.tsv", "admin-dong.tsv", "legal-dong.tsv", "admin-legal-link.tsv", "succession.tsv")
        into("org/nowstart/kradmincodes/sdk/snapshot")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.test {
    useJUnitPlatform()
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    reports {
        xml.required = true
    }
}

tasks.jacocoTestCoverageVerification {
    violationRules {
        rule {
            limit {
                counter = "LINE"
                minimum = "0.80".toBigDecimal()
            }
        }
    }
}

tasks.check {
    dependsOn(tasks.jacocoTestCoverageVerification)
}

// jar만 받아 쓰는 사람도 라이선스와 데이터 출처·이용 조건을 볼 수 있게 넣는다. 모듈 이름은 공개 후 바꾸면 사용자의 requires가 깨진다
tasks.jar {
    from(rootProject.files("LICENSE", "NOTICE")) { into("META-INF") }
    manifest { attributes("Automatic-Module-Name" to "org.nowstart.kradmincodes.sdk") }
}
