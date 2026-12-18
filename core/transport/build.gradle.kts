plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin { jvmToolchain(17) }

dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.core)
    // No slf4j binding on purpose: sshj logs go to the NOP logger, never to logcat.
    implementation(libs.sshj)
    implementation(libs.bouncycastle.prov)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(project(":core:keys"))
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    // Integration tests against a local sshd run only when these are set.
    listOf("HATCH_IT_HOST", "HATCH_IT_PORT", "HATCH_IT_USER", "HATCH_IT_PASSWORD", "HATCH_IT_KEY").forEach { k ->
        System.getenv(k)?.let { environment(k, it) }
    }
}
