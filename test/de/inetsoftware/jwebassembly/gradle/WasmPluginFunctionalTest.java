/*
 * Copyright 2026 Volker Berlin (i-net software)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.inetsoftware.jwebassembly.gradle;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Functional tests of the plugin with Gradle TestKit. The Gradle version can be set with the system property
 * "testGradleVersion".
 */
public class WasmPluginFunctionalTest {

    /** the compiler version for the tests, use a fix version for reproducible results */
    private static final String COMPILER_VERSION = System.getProperty( "testCompilerVersion", "0.4" );

    @Rule
    public TemporaryFolder      tempFolder       = new TemporaryFolder();

    private File                projectDir;

    @Before
    public void setup() throws IOException {
        projectDir = tempFolder.getRoot();
        write( "settings.gradle", "rootProject.name = 'hello'\n" );
        // the compiler detects exports by the annotation name, so no dependency to the JWebAssembly API is needed
        write( "src/main/java/de/inetsoftware/jwebassembly/api/annotation/Export.java", //
                        "package de.inetsoftware.jwebassembly.api.annotation;\n" //
                                        + "import java.lang.annotation.*;\n" //
                                        + "@Retention(RetentionPolicy.CLASS) @Target(ElementType.METHOD)\n" //
                                        + "public @interface Export { String name() default \"\"; }\n" );
        write( "src/main/java/sample/Hello.java", //
                        "package sample;\n" //
                                        + "import de.inetsoftware.jwebassembly.api.annotation.Export;\n" //
                                        + "public class Hello {\n" //
                                        + "    @Export public static int add( int a, int b ) { return a + b; }\n" //
                                        + "}\n" );
    }

    private void write( String path, String content ) throws IOException {
        File file = new File( projectDir, path );
        file.getParentFile().mkdirs();
        Files.write( file.toPath(), content.getBytes( StandardCharsets.UTF_8 ) );
    }

    private String read( String path ) throws IOException {
        return new String( Files.readAllBytes( new File( projectDir, path ).toPath() ), StandardCharsets.UTF_8 );
    }

    private static String groovyBuild( String wasmConfig ) {
        return "plugins {\n" //
                        + "    id 'de.inetsoftware.jwebassembly'\n" //
                        + "}\n" //
                        + "version = '1.0'\n" //
                        + "repositories {\n" //
                        + "    mavenLocal()\n" //
                        + "    mavenCentral()\n" //
                        + "}\n" //
                        + "wasm {\n" //
                        + "    compilerVersion = '" + COMPILER_VERSION + "'\n" //
                        + wasmConfig //
                        + "}\n";
    }

    private GradleRunner runner( String... args ) {
        List<String> arguments = new ArrayList<>( Arrays.asList( args ) );
        arguments.add( "--stacktrace" );
        GradleRunner runner = GradleRunner.create() //
                        .withProjectDir( projectDir ) //
                        .withPluginClasspath() //
                        .withArguments( arguments ) //
                        .forwardOutput();
        String gradleVersion = System.getProperty( "testGradleVersion" );
        if( gradleVersion != null && !gradleVersion.isEmpty() ) {
            runner.withGradleVersion( gradleVersion );
        }
        return runner;
    }

    @Test
    public void binary() throws IOException {
        write( "build.gradle", groovyBuild( "" ) );

        BuildResult result = runner( "build" ).build();
        assertEquals( TaskOutcome.SUCCESS, result.task( ":wasm" ).getOutcome() );

        byte[] wasm = Files.readAllBytes( new File( projectDir, "build/distributions/hello-1.0.wasm" ).toPath() );
        assertArrayEquals( new byte[] { 0, 'a', 's', 'm' }, Arrays.copyOf( wasm, 4 ) );
        assertTrue( new File( projectDir, "build/distributions/hello-1.0.wasm.js" ).isFile() );

        // second run must be up-to-date
        result = runner( "wasm" ).build();
        assertEquals( TaskOutcome.UP_TO_DATE, result.task( ":wasm" ).getOutcome() );

        // a deleted glue code file must be recreated
        assertTrue( new File( projectDir, "build/distributions/hello-1.0.wasm.js" ).delete() );
        result = runner( "wasm" ).build();
        assertEquals( TaskOutcome.SUCCESS, result.task( ":wasm" ).getOutcome() );
        assertTrue( new File( projectDir, "build/distributions/hello-1.0.wasm.js" ).isFile() );
    }

    @Test
    public void text() throws IOException {
        write( "build.gradle", groovyBuild( "    format = 'Text'\n    debugNames = true\n" ) );

        BuildResult result = runner( "wasm" ).build();
        assertEquals( TaskOutcome.SUCCESS, result.task( ":wasm" ).getOutcome() );

        String wat = read( "build/distributions/hello-1.0.wat" );
        assertTrue( wat, wat.contains( "(module" ) );
        assertTrue( wat, wat.contains( "add" ) );
        // the JavaScript glue code was missing in the text format with version 0.4 of the plugin
        assertTrue( new File( projectDir, "build/distributions/hello-1.0.wasm.js" ).isFile() );
    }

    /**
     * The syntax of the README of version 0.4 must work further.
     */
    @Test
    public void legacySyntax() throws IOException {
        write( "build.gradle", "plugins {\n" //
                        + "    id 'de.inetsoftware.jwebassembly'\n" //
                        + "}\n" //
                        + "repositories {\n" //
                        + "    mavenLocal()\n" //
                        + "    mavenCentral()\n" //
                        + "}\n" //
                        + "wasm {\n" //
                        + "    format = 'Text'\n" //
                        + "    compilerVersion = " + COMPILER_VERSION + "\n" //
                        + "    classpath = files()\n" //
                        + "    debugNames = true\n" //
                        + "    sourceMapBase = '../../src/main/java/'\n" //
                        + "    doFirst { assert it.properties == ['DebugNames':'true', 'SourceMapBase':'../../src/main/java/'] }\n" //
                        + "    doFirst { assert it.debugNames && it.sourceMapBase == '../../src/main/java/' }\n" //
                        + "    doFirst { assert compilerVersion.get() == '" + COMPILER_VERSION + "' }\n" //
                        + "}\n" );

        BuildResult result = runner( "build" ).build();
        assertEquals( TaskOutcome.SUCCESS, result.task( ":wasm" ).getOutcome() );
        assertTrue( new File( projectDir, "build/distributions/hello.wat" ).isFile() );
    }

    @Test
    public void properties() throws IOException {
        write( "build.gradle", groovyBuild( "    format = 'Text'\n" //
                        + "    debugNames = true\n" //
                        + "    properties['wasm.use_eh'] = false\n" // any type in the Groovy DSL
                        + "    properties.put( 'wasm.future_option', '42' )\n" // unknown properties are passed unchanged
                        + "    archiveFileName = 'module.wat'\n" //
                        + "    destinationDirectory = layout.buildDirectory.dir('web')\n" //
                        + "    doFirst { assert it.properties == ['DebugNames':'true', 'wasm.use_eh':false, 'wasm.future_option':'42', 'IgnoreNative':'false'] }\n" //
                        + "}\n" //
                        + "wasm.properties.put( 'IgnoreNative', 'false' )\n" //
                        + "wasm.doFirst { assert it.properties.IgnoreNative == 'false' }\n" //
                        + "wasm {\n" ) );

        BuildResult result = runner( "wasm", "--info" ).build();
        assertEquals( TaskOutcome.SUCCESS, result.task( ":wasm" ).getOutcome() );
        assertTrue( new File( projectDir, "build/web/module.wat" ).isFile() );
        assertTrue( new File( projectDir, "build/web/module.wasm.js" ).isFile() );
    }

    @Test
    public void kotlinDsl() throws IOException {
        write( "build.gradle.kts", "import de.inetsoftware.jwebassembly.gradle.OutputFormat\n" //
                        + "import de.inetsoftware.jwebassembly.gradle.WasmTask\n" //
                        + "plugins {\n" //
                        + "    id(\"de.inetsoftware.jwebassembly\")\n" //
                        + "}\n" //
                        + "repositories {\n" //
                        + "    mavenLocal()\n" //
                        + "    mavenCentral()\n" //
                        + "}\n" //
                        + "tasks.named<WasmTask>(\"wasm\") {\n" //
                        + "    compilerVersion.set(\"" + COMPILER_VERSION + "\")\n" //
                        + "    format.set(OutputFormat.Text)\n" //
                        + "    isDebugNames = true\n" //
                        + "    properties[\"wasm.use_eh\"] = \"false\"\n" //
                        + "    doFirst { check(properties == mapOf(\"DebugNames\" to \"true\", \"wasm.use_eh\" to \"false\")) }\n" //
                        + "}\n" );

        BuildResult result = runner( "wasm" ).build();
        assertEquals( TaskOutcome.SUCCESS, result.task( ":wasm" ).getOutcome() );
        assertTrue( new File( projectDir, "build/distributions/hello.wat" ).isFile() );
    }

    @Test
    public void configurationCache() throws IOException {
        write( "build.gradle", groovyBuild( "" ) );

        BuildResult result = runner( "wasm", "--configuration-cache" ).build();
        assertEquals( TaskOutcome.SUCCESS, result.task( ":wasm" ).getOutcome() );
        assertFalse( result.getOutput(), result.getOutput().contains( "problems were found" ) );

        assertTrue( new File( projectDir, "build/distributions/hello-1.0.wasm" ).delete() );
        result = runner( "wasm", "--configuration-cache" ).build();
        assertTrue( result.getOutput(), result.getOutput().contains( "Reusing configuration cache" ) );
        assertEquals( TaskOutcome.SUCCESS, result.task( ":wasm" ).getOutcome() );
    }

    /**
     * The copy sample of the README.
     */
    @Test
    public void copyOutputs() throws IOException {
        write( "build.gradle", groovyBuild( "" ) //
                        + "tasks.register('copyWasm', Copy) {\n" //
                        + "    from wasm.archiveFile, wasm.javaScriptFile\n" //
                        + "    into layout.buildDirectory.dir('webapp')\n" //
                        + "}\n" );

        BuildResult result = runner( "copyWasm" ).build();
        assertEquals( TaskOutcome.SUCCESS, result.task( ":wasm" ).getOutcome() );
        assertTrue( new File( projectDir, "build/webapp/hello-1.0.wasm" ).isFile() );
        assertTrue( new File( projectDir, "build/webapp/hello-1.0.wasm.js" ).isFile() );
    }

    @Test
    public void compileError() throws IOException {
        write( "build.gradle", groovyBuild( "" ) );
        write( "src/main/java/sample/Native.java", //
                        "package sample;\n" //
                                        + "import de.inetsoftware.jwebassembly.api.annotation.Export;\n" //
                                        + "public class Native {\n" //
                                        + "    @Export public static int call() { return nativeCall(); }\n" //
                                        + "    private static native int nativeCall();\n" //
                                        + "}\n" );

        BuildResult result = runner( "wasm" ).buildAndFail();
        assertEquals( TaskOutcome.FAILED, result.task( ":wasm" ).getOutcome() );
        assertTrue( result.getOutput(), result.getOutput().contains( "WASM compile failed" ) );
    }
}
