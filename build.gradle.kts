plugins {
	kotlin("jvm") version "2.4.0"
	application
}

group = "WebServer"
version = "1.0-SNAPSHOT"

repositories {
	mavenCentral()
}

dependencies {
	implementation("R3:R3:1.0-SNAPSHOT")
	testImplementation(kotlin("test"))
}

sourceSets {
	main {
		java.srcDirs("src/main/kotlin")
		kotlin.srcDirs("src/main/kotlin")
	}
	test {
		java.srcDirs("src/test/kotlin")
		kotlin.srcDirs("src/test/kotlin")
	}
}

kotlin {
	jvmToolchain(25)
}

application {
	mainClass.set("WebServerKt")
}

tasks.processResources {
	duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.withType<Jar> {
	duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.jar {
	manifest {
		attributes["Main-Class"] = "WebServerKt"
	}
	from(sourceSets.main.get().output)
	dependsOn(configurations.runtimeClasspath)
	from({
		configurations.runtimeClasspath.get().map { file ->
			if (file.isDirectory) file else zipTree(file)
		}
	})
}

val fatJar = tasks.register<Jar>("fatJar") {
	group = "build"
	description = "Creates a standalone executable fat JAR containing WebServer and all dependencies."
	archiveBaseName.set("WebServer")
	archiveClassifier.set("")
	archiveVersion.set("")
	manifest {
		attributes["Main-Class"] = "WebServerKt"
	}
	duplicatesStrategy = DuplicatesStrategy.EXCLUDE
	from(sourceSets.main.get().output)
	dependsOn(configurations.runtimeClasspath)
	from({
		configurations.runtimeClasspath.get().map { file ->
			if (file.isDirectory) file else zipTree(file)
		}
	})
}

tasks.build {
	dependsOn(fatJar)
}

tasks.test {
	useJUnitPlatform()
}
