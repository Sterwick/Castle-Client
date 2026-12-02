plugins {
	id("java")
}

repositories {
	maven("https://maven.caffeinemc.net/releases") {
		content { includeGroup("net.caffeinemc") }
	}
	maven("https://maven.fabricmc.net/") {
		content { includeGroup("net.fabricmc") }
	}
}

// Iris 26.2 common sources live in src/iris/java. They are compiled on demand
// by :game:compileIrisJava while the runtime hooks are being ported, so the
// normal game build stays green.
val irisSourceSet = sourceSets.create("iris") {
	java.srcDir("src/iris/java")
	compileClasspath += sourceSets["main"].output
	runtimeClasspath += output + compileClasspath
}
configurations[irisSourceSet.implementationConfigurationName].extendsFrom(configurations.implementation.get())
configurations[irisSourceSet.compileOnlyConfigurationName].extendsFrom(configurations.compileOnly.get())

dependencies {
	"irisCompileOnly"("net.caffeinemc:sodium-fabric:0.9.2+mc26.2")
	"irisCompileOnly"("net.fabricmc:fabric-loader:0.19.2")
	"irisCompileOnly"("net.fabricmc:sponge-mixin:0.15.4+mixin.0.8.7")
	"irisCompileOnly"("io.github.llamalad7:mixinextras-fabric:0.5.1")
	"irisImplementation"("org.anarres:jcpp:1.4.14")
	"irisImplementation"("org.antlr:antlr4-runtime:4.13.1")
	"irisImplementation"("io.github.douira:glsl-transformer:3.0.0-pre3")
	"irisCompileOnly"("org.ow2.asm:asm-tree:9.8")
	"irisCompileOnly"(files("libs/DHApi.jar"))
}

dependencies {
	implementation(project(":platform"))

	// Vanilla 26.2 dependency set, generated from the official version JSON
	// (https://piston-meta.mojang.com/v1/packages/73300f962b1d9c183957806be67850b740d3c949/26.2.json)
	implementation("at.yawk.lz4:lz4-java:1.10.1")
	implementation("com.azure:azure-json:1.4.0")
	implementation("com.github.oshi:oshi-core:6.9.0")
	implementation("com.google.code.gson:gson:2.14.0")
	implementation("com.google.guava:failureaccess:1.0.3")
	implementation("com.google.guava:guava:33.6.0-jre")
	implementation("com.ibm.icu:icu4j:78.3")
	implementation("com.microsoft.azure:msal4j:1.24.1")
	implementation("com.mojang:authlib:9.0.75")
	implementation("com.mojang:blocklist:1.0.10")
	implementation("com.mojang:brigadier:1.3.10")
	implementation("com.mojang:datafixerupper:10.0.21")
	implementation("com.mojang:jtracy:1.0.37")
	implementation("com.mojang:logging:1.7.12")
	implementation("com.mojang:patchy:2.2.10")
	implementation("com.mojang:text2speech:1.19.12")
	// ViaVersion/ViaBackwards for cross-version server joins (background Via mod).
	implementation("com.viaversion:viaversion-common:5.12.2")
	implementation("com.viaversion:viabackwards-common:5.12.2")
	implementation("commons-codec:commons-codec:1.22.0")
	implementation("commons-io:commons-io:2.20.0")
	implementation("io.netty:netty-buffer:4.2.15.Final")
	implementation("io.netty:netty-codec-base:4.2.15.Final")
	implementation("io.netty:netty-codec-compression:4.2.15.Final")
	implementation("io.netty:netty-codec-http:4.2.15.Final")
	implementation("io.netty:netty-common:4.2.15.Final")
	implementation("io.netty:netty-handler:4.2.15.Final")
	implementation("io.netty:netty-resolver:4.2.15.Final")
	implementation("io.netty:netty-transport-classes-epoll:4.2.15.Final")
	implementation("io.netty:netty-transport-classes-kqueue:4.2.15.Final")
	implementation("io.netty:netty-transport-native-epoll:4.2.15.Final:linux-x86_64")
	implementation("io.netty:netty-transport-native-unix-common:4.2.15.Final")
	implementation("io.netty:netty-transport:4.2.15.Final")
	implementation("it.unimi.dsi:fastutil:8.5.18")
	implementation("net.java.dev.jna:jna-platform:5.17.0")
	implementation("net.java.dev.jna:jna:5.17.0")
	implementation("net.sf.jopt-simple:jopt-simple:5.0.4")
	implementation("org.apache.commons:commons-compress:1.28.0")
	implementation("org.apache.commons:commons-lang3:3.20.0")
	implementation("org.apache.logging.log4j:log4j-api:2.26.0")
	implementation("org.apache.logging.log4j:log4j-core:2.26.0")
	implementation("org.apache.logging.log4j:log4j-slf4j2-impl:2.26.0")
	implementation("org.jcraft:jorbis:0.0.17")
	implementation("org.joml:joml:1.10.8")
	implementation("org.jspecify:jspecify:1.0.0")
	implementation("org.slf4j:slf4j-api:2.0.17")

	// Compile-time only: referenced by decompiled sources, not shipped at runtime
	compileOnly("org.jetbrains:annotations:26.0.2")
	compileOnly("org.teavm:teavm-interop:0.13.1")
	compileOnly("org.teavm:teavm-jso:0.13.1") // Isolated mod bridge only
	compileOnly("org.teavm:teavm-jso-apis:0.13.1") // Isolated mod bridge typed arrays
	compileOnly("ca.weblite:java-objc-bridge:1.1") // MacosUtil (mac-only path)

	// LWJGL 3.4.1 — plain core instead of Mojang's :unsafe classifier variant
	// (same API; swap to :unsafe + transitive excludes if MemoryUtil perf matters)
	implementation("org.lwjgl:lwjgl:3.4.1")
	implementation("org.lwjgl:lwjgl-freetype:3.4.1")
	implementation("org.lwjgl:lwjgl-glfw:3.4.1")
	implementation("org.lwjgl:lwjgl-jemalloc:3.4.1")
	implementation("org.lwjgl:lwjgl-openal:3.4.1")
	implementation("org.lwjgl:lwjgl-opengl:3.4.1")
	implementation("org.lwjgl:lwjgl-shaderc:3.4.1")
	implementation("org.lwjgl:lwjgl-spvc:3.4.1")
	implementation("org.lwjgl:lwjgl-stb:3.4.1")
	implementation("org.lwjgl:lwjgl-tinyfd:3.4.1")
	implementation("org.lwjgl:lwjgl-vma:3.4.1")
	implementation("org.lwjgl:lwjgl-vulkan:3.4.1")

	runtimeOnly("com.mojang:jtracy:1.0.37:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-freetype:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-glfw:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-jemalloc:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-openal:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-opengl:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-shaderc:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-spvc:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-stb:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-tinyfd:3.4.1:natives-linux")
	runtimeOnly("org.lwjgl:lwjgl-vma:3.4.1:natives-linux")
}

tasks.register<JavaExec>("eaglerServerPausePolicyTest") {
	group = "verification"
	description = "Checks LAN pause exemption and paused worldgen scheduling."
	classpath = sourceSets["test"].runtimeClasspath
	mainClass.set("net.lax1dude.eaglercraft.v1_8.sp.server.EaglerServerPausePolicyTest")
}

val webSocketPacketBridgePolicyTestClasses = tasks.register<JavaCompile>("webSocketPacketBridgePolicyTestClasses") {
	group = "verification"
	description = "Compiles the isolated WebSocket packet bridge policy check."
	source = fileTree("src/test/java") {
		include("net/lax1dude/eaglercraft/v1_8/socket/WebSocketPacketBridgePolicyTest.java")
	}
	classpath = sourceSets["main"].runtimeClasspath
	destinationDirectory.set(layout.buildDirectory.dir("websocket-packet-bridge-policy-test"))
}

tasks.register<JavaExec>("webSocketPacketBridgePolicyTest") {
	group = "verification"
	description = "Checks direct-Eagler packet compatibility and relay retry policy."
	dependsOn(webSocketPacketBridgePolicyTestClasses)
	classpath = files(webSocketPacketBridgePolicyTestClasses.flatMap { it.destinationDirectory }) + sourceSets["main"].runtimeClasspath
	mainClass.set("net.lax1dude.eaglercraft.v1_8.socket.WebSocketPacketBridgePolicyTest")
}


tasks.register<JavaExec>("runIrisHarness") {
	group = "verification"
	description = "Loads a bundled shader pack through the vendored Iris loader."
	dependsOn("compileIrisJava")
	classpath = sourceSets["main"].runtimeClasspath + sourceSets["iris"].runtimeClasspath
	mainClass.set("net.irisshaders.iris.CastleIrisHarness")
	args("ComplementaryReimagined_r5.10.zip")
	workingDir = projectDir
	systemProperty("castle.iris.gameDir", rootDir.absolutePath)
	systemProperty("castle.iris.configDir", layout.buildDirectory.dir("iris-config").get().asFile.absolutePath)
}
