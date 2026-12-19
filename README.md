JWebAssembly Gradle Plugin
======

[![License](https://img.shields.io/github/license/i-net-software/jwebassembly-gradle.svg)](https://github.com/i-net-software/JWebAssembly-Gradle/blob/master/LICENSE.txt)
[![Maven metadata URL](https://img.shields.io/maven-metadata/v?label=Plugin&metadataUrl=https%3A%2F%2Fplugins.gradle.org%2Fm2%2Fde%2Finetsoftware%2Fjwebassembly%2Fde.inetsoftware.jwebassembly.gradle.plugin%2Fmaven-metadata.xml)](https://plugins.gradle.org/plugin/de.inetsoftware.jwebassembly)

This is a Gradle plugin for the [JWebAssembly](https://github.com/i-net-software/JWebAssembly) compiler, a Java bytecode to [WebAssembly](https://webassembly.org/) converter. It produces the WASM and JavaScript files from your *.java, *.class and/or *.jar files.

## Requirements

* Gradle 7.6 or newer (tested with Gradle 7.6, 8.x and 9.x). The plugin itself runs with Java 8 or newer, so you can use it with Gradle 8 and Java 8.
* The plugin is compatible with the [configuration cache](https://docs.gradle.org/current/userguide/configuration_cache.html).

## Usage

The plugin applies the Java plugin and compiles the class files of the `main` source set. It adds the task `wasm` which is executed with `assemble` and `build`.

Groovy DSL (`build.gradle`):

```gradle
plugins {
    id 'de.inetsoftware.jwebassembly' version '0.5'
}

repositories {
    mavenCentral()
}

dependencies {
    // annotations like @Export and @Import and the DOM wrapper API
    implementation 'de.inetsoftware:jwebassembly-api:0.5'
}

wasm {
    compilerVersion = '0.5'  // the version of the JWebAssembly compiler, default is '+'
    format = 'Text'          // 'Binary' (*.wasm) or 'Text' (*.wat), default is 'Binary'
    debugNames = true
}
```

Kotlin DSL (`build.gradle.kts`):

```kotlin
import de.inetsoftware.jwebassembly.gradle.OutputFormat
import de.inetsoftware.jwebassembly.gradle.WasmTask

plugins {
    id("de.inetsoftware.jwebassembly") version "0.5"
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("de.inetsoftware:jwebassembly-api:0.5")
}

tasks.named<WasmTask>("wasm") {
    compilerVersion.set("0.5")
    format.set(OutputFormat.Text)
    isDebugNames = true
}
```

Run it with `gradle wasm` or `gradle build`.

## Configuration of the task `wasm`

| Property | Default | Description |
| -------- | ------- | ----------- |
| `compilerVersion` | `'+'` | Version of the compiler `de.inetsoftware:jwebassembly-compiler`, e.g. `'0.5'`. It can also be full Maven coordinates like `'com.github.i-net-software:jwebassembly:master-SNAPSHOT'`. Set a fixed version for reproducible builds. |
| `format` | `'Binary'` | `'Binary'` creates a *.wasm file, `'Text'` creates a *.wat file. |
| `debugNames` | `false` | Add debug names for functions, types, globals, etc. to the output (compiler property `DebugNames`). |
| `sourceMapBase` | | Relative path between the final wasm file location and the source files for the source map, e.g. `'../../src/main/java/'` (compiler property `SourceMapBase`). |
| `properties` | empty | Any property of the compiler, see [Compiler properties](#compiler-properties). |
| `classpath` | compile classpath of `main` | The libraries in which referenced classes are searched. Only the used methods are compiled. |
| `source` | classes of `main` | The class files, directories and jar files that are compiled. Add more with `from(...)`. |
| `destinationDirectory` | `build/distributions` | The output directory. |
| `archiveFileName` | `[archivesName]-[version].wasm` | The file name of the module. It is built from `archiveBaseName`, `archiveAppendix`, `archiveVersion`, `archiveClassifier` and `archiveExtension` like for jar files. |

## Compiler properties

The output of the compiler is controlled with properties. The map `properties` is passed unchanged to the compiler. So you can use every property of the compiler version that you use, also properties of future compiler versions. The available properties are described in the [documentation of the compiler](https://github.com/i-net-software/JWebAssembly#compiler-properties).

```gradle
wasm {
    properties['wasm.use_gc'] = true
    properties['wasm.use_eh'] = true
}
```

```kotlin
tasks.named<WasmTask>("wasm") {
    properties["wasm.use_gc"] = "true"
    properties["wasm.use_eh"] = "true"
}
```

## Versions

The plugin and the compiler have independent versions. The plugin downloads the compiler version that you set with `compilerVersion`. A new compiler version usually needs no new plugin version.

## Output

The compiler writes all files into the `destinationDirectory`, by default `build/distributions`. With the project name `hello` and the version `1.0`:

| File | Description |
| ---- | ----------- |
| `hello-1.0.wasm` | The WebAssembly module (or `hello-1.0.wat` with `format = 'Text'`). |
| `hello-1.0.wasm.js` | The JavaScript glue code with the imports of the module. It is always required. |
| `hello-1.0.wasm.map` | The source map (only with the binary format and `debugNames = true`). |

The read-only task properties `archiveFile`, `javaScriptFile` and `sourceMapFile` point to these files, for example to copy them into a web application:

```gradle
tasks.register('copyWasm', Copy) {
    from wasm.archiveFile, wasm.javaScriptFile
    into layout.buildDirectory.dir('webapp')
}
```

If you want a file name without version, set `archiveFileName = 'hello.wasm'`.

Load the module in the browser:

```html
<script src="hello-1.0.wasm.js"></script>
<script>
  WebAssembly.instantiateStreaming(fetch('hello-1.0.wasm'), wasmImports)
    .then(obj => obj.instance.exports.main());
</script>
```

## Logging

The log level of Gradle is passed to the compiler. With `--info` the compiler files and with `--debug` all details of the compiler are printed.

## Migration from version 0.4

* The plugin can now be used with the `plugins {}` block. If you use the old `buildscript {}` block, use the classpath `de.inetsoftware:jwebassembly-gradle:0.5`. The old Maven group `gradle.plugin.de.inetsoftware` is not used anymore.
* The task `wasm` is now a dependency of `assemble` (before `build`).
* The task is no longer an archive task. The properties `archiveFileName`, `archiveBaseName`, `archiveVersion`, `destinationDirectory`, `archiveFile` and `from(...)` work like before.
* `compilerVersion` and `format` are now lazy Gradle properties (`Property`). The Groovy syntax `format = 'Text'` or `compilerVersion = 0.5` works as before.
* With `format = 'Text'` the JavaScript glue code (`*.wasm.js`) is now also written.

For a more [complete description](https://github.com/i-net-software/JWebAssembly/wiki/Build-with-Gradle) look into the wiki documentation.

## Build the plugin

The plugin is built with Gradle 8 so that it can run with Java 8:

```
gradle build                                  // includes the functional tests with Gradle TestKit
gradle functionalTest -PtestGradleVersion=7.6.6 // test with another Gradle version
gradle publishToMavenLocal                    // for local tests
gradle publishPlugins                         // publish to the Gradle Plugin Portal
```
