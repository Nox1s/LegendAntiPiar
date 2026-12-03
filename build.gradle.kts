plugins {
    java
}

group = "ru.legendmine"
version = "1.3.1-SNAPSHOT"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    // Adventure-компоненты проверяются интеграционным тестом персональной цензуры.
    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.processResources {
    val resourceValues = mapOf("version" to project.version)
    inputs.properties(resourceValues)
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand(resourceValues)
    }
}

tasks.jar {
    archiveBaseName.set("LegendAntiPiar")
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    // Внешние runtime-библиотеки загружаются сервером из plugin.yml -> libraries.
    // В JAR остаются только классы и ресурсы самого LegendAntiPiar.
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
}

tasks.test {
    useJUnitPlatform()
}


// Отдельный compile-time артефакт для разработчиков сторонних чат-плагинов.
// Runtime API-классы также входят в основной LegendAntiPiar JAR и предоставляются
// стороннему плагину через softdepend: [LegendAntiPiar].
tasks.register<Jar>("apiJar") {
    dependsOn(tasks.classes)
    archiveBaseName.set("LegendAntiPiar-API")
    archiveClassifier.set("")
    from(sourceSets.main.get().output) {
        include("ru/legendmine/antipiar/api/ChatModerationService.class")
        include("ru/legendmine/antipiar/api/ChatModerationProvider.class")
        include("ru/legendmine/antipiar/api/ModerationReason.class")
        include("ru/legendmine/antipiar/api/ModerationResult.class")
    }
}

tasks.register<Jar>("apiSourcesJar") {
    archiveBaseName.set("LegendAntiPiar-API")
    archiveClassifier.set("sources")
    from("src/main/java/ru/legendmine/antipiar/api") {
        include("ChatModerationService.java")
        include("ChatModerationProvider.java")
        include("ModerationReason.java")
        include("ModerationResult.java")
    }
}

tasks.named("assemble") {
    dependsOn("apiJar", "apiSourcesJar")
}
