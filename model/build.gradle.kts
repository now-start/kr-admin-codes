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
    coordinates(group.toString(), "kr-admin-codes-model", version.toString())
    pom {
        name = "kr-admin-codes model"
        description = "대한민국 행정동·법정동 코드와 변경 이력 레코드 (kr-admin-codes SDK가 반환하는 타입)"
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
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj.core)
    testRuntimeOnly(libs.junit.platform.launcher)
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
    manifest { attributes("Automatic-Module-Name" to "org.nowstart.kradmincodes.model") }
}
