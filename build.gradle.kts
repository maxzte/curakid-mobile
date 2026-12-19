import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
    alias(libs.plugins.detekt) apply false
    jacoco
}

val kotlinMetadataJvm = libs.kotlin.metadata.jvm.get()

subprojects {
    apply(plugin = "jacoco")

    configurations.configureEach {
        resolutionStrategy.force(
            "${kotlinMetadataJvm.module.group}:${kotlinMetadataJvm.module.name}:${kotlinMetadataJvm.version}"
        )
    }

    configure<JacocoPluginExtension> {
        toolVersion = "0.8.14"
    }

    if (subprojects.isEmpty()) {
        apply(plugin = "dev.detekt")

        configure<dev.detekt.gradle.extensions.DetektExtension> {
            buildUponDefaultConfig.set(true)
            config.setFrom(rootProject.files("config/detekt/detekt.yml"))
            parallel.set(true)
        }

        tasks.named<dev.detekt.gradle.Detekt>("detekt").configure {
            setSource(files("src/main/java", "src/main/kotlin"))
            exclude("**/build/**")
        }
    }

    plugins.withId("com.android.application") {
        configure<ApplicationExtension> {
            buildTypes {
                getByName("debug") {
                    enableUnitTestCoverage = true
                }
            }
        }
    }

    plugins.withId("com.android.library") {
        configure<LibraryExtension> {
            buildTypes {
                getByName("debug") {
                    enableUnitTestCoverage = true
                }
            }
        }
    }

    plugins.withId("org.jetbrains.kotlin.plugin.compose") {
        configure<org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension> {
            stabilityConfigurationFiles.add(
                rootProject.layout.projectDirectory.file("config/compose/compose_compiler_config.conf")
            )
            if (rootProject.findProperty("composeCompilerReports") == "true") {
                val reportsDir = layout.buildDirectory.dir("compose_compiler")
                reportsDestination.set(reportsDir)
                metricsDestination.set(reportsDir)
            }
        }
    }

    tasks.withType<Test> {
        configure<JacocoTaskExtension> {
            isEnabled = true
            isIncludeNoLocationClasses = true
            excludes = listOf(
                "jdk.internal.*",
                "jdk.proxy*",
                "jdk.proxy2.*",
                "sun.util.*",
                "*.Proxy*",
                "*.Proxy"
            )
        }
    }
}

val jacocoFileFilter = listOf(
    "**/R.class", "**/R$*.class", "**/BuildConfig.*", "**/Manifest*.*",
    "**/*Test*.*", "android/**/*.*", "**/*Hilt*.*", "**/Hilt_*.*",
    "**/*_Factory.*", "**/*_Factory$*.*", "**/*_MembersInjector.*", "**/*_HiltModules*.*",
    "**/*_GeneratedInjector.*", "**/*_ComponentTreeDeps.*",
    "**/*Module_*Factory.*", "**/*_Provide*Factory.*",
    "**/*_Impl.*", "**/*_Impl$*.*",
    "**/hilt_aggregated_deps/**", "**/dagger/hilt/**", "**/Dagger*.*"
)

fun Project.jacocoDebugClasses(leafProjects: List<Project>) = leafProjects.map { subproject ->
    val buildDir = subproject.layout.buildDirectory
    if (subproject.plugins.hasPlugin("com.google.dagger.hilt.android")) {
        fileTree(buildDir.dir("intermediates/classes/debug/transformDebugClassesWithAsm/dirs")) {
            exclude(jacocoFileFilter)
        }
    } else {
        fileTree(buildDir.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes")) { exclude(jacocoFileFilter) } +
            fileTree(buildDir.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")) { exclude(jacocoFileFilter) } +
            fileTree(buildDir.dir("classes/kotlin/main")) { exclude(jacocoFileFilter) } +
            fileTree(buildDir.dir("classes/java/main")) { exclude(jacocoFileFilter) }
    }
}

fun Project.jacocoMainSources(leafProjects: List<Project>) = leafProjects.flatMap { subproject ->
    listOf(
        "${subproject.projectDir}/src/main/java",
        "${subproject.projectDir}/src/main/kotlin"
    )
}

fun Project.jacocoExecutionData(leafProjects: List<Project>) = leafProjects.flatMap { subproject ->
    val buildDir = subproject.layout.buildDirectory
    listOf(
        fileTree(buildDir.dir("jacoco")) {
            include("test.exec")
        },
        fileTree(buildDir.dir("outputs/unit_test_code_coverage")) {
            include("debugUnitTest/testDebugUnitTest.exec", "debug/testDebugUnitTest.exec")
        }
    )
}

tasks.register<JacocoReport>("jacocoRootReport") {
    description = "Generates consolidated Jacoco code coverage report for debug build"
    val leafProjects = subprojects.filter { it.subprojects.isEmpty() }
    dependsOn(
        leafProjects.map { subproject ->
            val taskName = if (subproject.path == ":core:domain") "test" else "testDebugUnitTest"
            "${subproject.path}:$taskName"
        }
    )

    reports {
        xml.required.set(true)
        html.required.set(true)
    }

    sourceDirectories.setFrom(files(jacocoMainSources(leafProjects)))
    classDirectories.setFrom(provider { jacocoDebugClasses(leafProjects) })
    executionData.setFrom(files(jacocoExecutionData(leafProjects)))
}

tasks.register<JacocoCoverageVerification>("jacocoRootVerification") {
    description = "Verifies minimum consolidated Jacoco code coverage for debug build"
    val leafProjects = subprojects.filter { it.subprojects.isEmpty() }
    dependsOn("jacocoRootReport")

    sourceDirectories.setFrom(files(jacocoMainSources(leafProjects)))
    classDirectories.setFrom(provider { jacocoDebugClasses(leafProjects) })
    executionData.setFrom(files(jacocoExecutionData(leafProjects)))

    violationRules {
        rule {
            limit {
                counter = "INSTRUCTION"
                value = "COVEREDRATIO"
                minimum = "0.65".toBigDecimal()
            }
        }
    }
}
