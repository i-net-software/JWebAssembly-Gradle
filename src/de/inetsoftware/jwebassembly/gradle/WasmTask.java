/*
 * Copyright 2018 - 2026 Volker Berlin (i-net software)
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

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import javax.inject.Inject;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.RegularFile;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.ClasspathNormalizer;
import org.gradle.api.tasks.IgnoreEmptyDirectories;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.SkipWhenEmpty;
import org.gradle.api.tasks.TaskAction;

/**
 * The wasm task. It compiles class files to a WebAssembly module (*.wasm or *.wat) with the JavaScript glue code
 * (*.wasm.js) and an optional source map (*.wasm.map).
 *
 * @author Volker Berlin
 */
public class WasmTask extends DefaultTask {

    private final ConfigurableFileCollection source;

    private final ConfigurableFileCollection classpath;

    private final ConfigurableFileCollection compilerClasspath;

    private final Property<String>           compilerVersion;

    private final Property<OutputFormat>     format;

    private final Map<String, String>        props = new HashMap<>();

    private final DirectoryProperty          destinationDirectory;

    private final Property<String>           archiveBaseName;

    private final Property<String>           archiveAppendix;

    private final Property<String>           archiveVersion;

    private final Property<String>           archiveClassifier;

    private final Property<String>           archiveExtension;

    private final Property<String>           archiveFileName;

    private final RegularFileProperty        archiveFile;

    private final RegularFileProperty        javaScriptFile;

    private final RegularFileProperty        sourceMapFile;

    /**
     * Create instance and set initial values.
     *
     * @param objects
     *            the factory for the properties
     */
    @Inject
    public WasmTask( ObjectFactory objects ) {
        source = objects.fileCollection();
        classpath = objects.fileCollection();
        compilerClasspath = objects.fileCollection();
        // internal input: a changed compiler must run the task again, but it is not part of the public API
        getInputs().files( compilerClasspath ).withPropertyName( "compilerClasspath" ).withNormalizer( ClasspathNormalizer.class );
        compilerVersion = objects.property( String.class ).convention( "+" );
        format = objects.property( OutputFormat.class ).convention( OutputFormat.Binary );

        destinationDirectory = objects.directoryProperty();
        archiveBaseName = objects.property( String.class );
        archiveAppendix = objects.property( String.class );
        archiveVersion = objects.property( String.class );
        archiveClassifier = objects.property( String.class );
        archiveExtension = objects.property( String.class ).convention( format.map( f -> f == OutputFormat.Binary ? "wasm" : "wat" ) );
        archiveFileName = objects.property( String.class ).convention( getProject().provider( this::defaultArchiveFileName ) );

        // The output files are properties so that Gradle knows this task as their producer.
        // The glue code and the source map are written next to the module. The source map is only written in some cases.
        archiveFile = objects.fileProperty().value( destinationDirectory.file( archiveFileName ) );
        archiveFile.disallowChanges();
        javaScriptFile = objects.fileProperty().value( destinationDirectory.file( archiveFileName.map( name -> baseName( name ) + ".wasm.js" ) ) );
        javaScriptFile.disallowChanges();
        sourceMapFile = objects.fileProperty().value( destinationDirectory.file( archiveFileName.map( name -> baseName( name ) + ".wasm.map" ) ) );
        sourceMapFile.disallowChanges();
    }

    /**
     * Calculate the default file name from its parts like the archive tasks: [baseName]-[appendix]-[version]-[classifier].[extension]
     *
     * @return the name
     */
    private String defaultArchiveFileName() {
        StringBuilder name = new StringBuilder();
        for( Property<String> part : Arrays.asList( archiveBaseName, archiveAppendix, archiveVersion, archiveClassifier ) ) {
            String value = part.getOrNull();
            if( value != null && !value.isEmpty() ) {
                if( name.length() > 0 ) {
                    name.append( '-' );
                }
                name.append( value );
            }
        }
        String extension = archiveExtension.getOrNull();
        if( extension != null && !extension.isEmpty() ) {
            name.append( '.' ).append( extension );
        }
        return name.toString();
    }

    /**
     * The class files, directories and jar files that should be compiled. Default is the output of the main source
     * set.
     *
     * @return the source files
     */
    @InputFiles
    @SkipWhenEmpty
    @IgnoreEmptyDirectories
    @PathSensitive( PathSensitivity.RELATIVE )
    public ConfigurableFileCollection getSource() {
        return source;
    }

    /**
     * Adds files, directories or jar files that should be compiled. The parameters are evaluated as per
     * {@link org.gradle.api.Project#files(Object...)}.
     *
     * @param paths
     *            the files to add
     * @return this
     */
    public WasmTask from( Object... paths ) {
        source.from( paths );
        return this;
    }

    /**
     * The libraries which are used to find referenced classes. Only the used methods of the libraries are compiled.
     * Default is the compile classpath of the main source set.
     *
     * @return The classpath.
     */
    @Classpath
    public ConfigurableFileCollection getClasspath() {
        return classpath;
    }

    /**
     * Sets the classpath to use to compile the wasm file. This replace the current value.
     *
     * @param configuration
     *            The classpath. Must not be null, but may be empty.
     */
    public void setClasspath( FileCollection configuration ) {
        classpath.setFrom( configuration );
    }

    /**
     * The resolved compiler with its dependencies, set by the plugin from the configuration "wasmCompiler". This is
     * internal and not part of the public API. It is registered as input in the constructor.
     *
     * @return the compiler classpath
     */
    ConfigurableFileCollection compilerClasspath() {
        return compilerClasspath;
    }

    /**
     * The JWebAssembly compiler version. This can be value like '+', '0.4' or full Maven coordinates like
     * 'com.github.i-net-software:jwebassembly:master-SNAPSHOT'. Default is '+'.
     *
     * @return the current version
     */
    @Input
    public Property<String> getCompilerVersion() {
        return compilerVersion;
    }

    /**
     * Set the JWebAssembly compiler version. This can be value like '+', '0.4' or full Maven coordinates like
     * 'com.github.i-net-software:jwebassembly:master-SNAPSHOT'.
     *
     * @param version
     *            the new version
     */
    public void setCompilerVersion( String version ) {
        compilerVersion.set( version );
    }

    /**
     * Set the JWebAssembly compiler version as number. This is needed for the Groovy DSL: compilerVersion = 0.4
     *
     * @param version
     *            the new version
     */
    public void setCompilerVersion( Number version ) {
        compilerVersion.set( String.valueOf( version ) );
    }

    /**
     * The output format, 'Binary' (*.wasm) or 'Text' (*.wat). Default is 'Binary'.
     *
     * @return the current format
     */
    @Input
    public Property<OutputFormat> getFormat() {
        return format;
    }

    /**
     * Set the compiler output format. Possible values are 'Binary' and 'Text'
     *
     * @param format
     *            the new format
     */
    public void setFormat( OutputFormat format ) {
        this.format.set( format );
    }

    /**
     * Set the compiler output format. Possible values are 'Binary' and 'Text' (case insensitive). This is needed for
     * the Groovy DSL: format = 'Text'
     *
     * @param format
     *            the new format
     */
    public void setFormat( String format ) {
        for( OutputFormat value : OutputFormat.values() ) {
            if( value.name().equalsIgnoreCase( format ) ) {
                this.format.set( value );
                return;
            }
        }
        throw new IllegalArgumentException( "Unknown format '" + format + "'. Possible values are: " + Arrays.toString( OutputFormat.values() ) );
    }

    /**
     * Generates textual names for function types, globals, labels etc.
     *
     * @return true, if set
     */
    @Input
    public boolean isDebugNames() {
        return Boolean.parseBoolean( getProperty( "DebugNames" ) );
    }

    /**
     * Generates textual names for function types, globals, labels etc.
     *
     * @param debugNames
     *            new value
     */
    public void setDebugNames( boolean debugNames ) {
        setProperty( "DebugNames", Boolean.toString( debugNames ) );
    }

    /**
     * Get the source files location.
     *
     * @return current location
     */
    @Input
    public String getSourceMapBase() {
        String str = getProperty( "SourceMapBase" );
        return str == null ? "" : str;
    }

    /**
     * Property for an absolute or relative path between the final wasm file location and the source files location.
     * If not empty it should end with a slash like "../../src/main/java/".
     *
     * @param sourceMapBase
     *            new value
     */
    public void setSourceMapBase( String sourceMapBase ) {
        setProperty( "SourceMapBase", sourceMapBase );
    }

    /**
     * Get all properties. The properties are passed unchanged to the compiler. See the compiler documentation of the
     * used version for the available properties.
     *
     * @return the properties container
     */
    @Input
    public Map<String, String> getProperties() {
        return props;
    }

    /**
     * Get a property of the compiler
     *
     * @param key
     *            the name of the property
     * @return the property value
     */
    public String getProperty( String key ) {
        Object value = props.get( key );
        return value == null ? null : value.toString();
    }

    /**
     * Set a property for the compiler. See the compiler documentation of the used version for details.
     *
     * @param key
     *            the property key
     * @param value
     *            the value
     */
    public void setProperty( String key, String value ) {
        if( value != null ) {
            props.put( key, value );
        } else {
            props.remove( key );
        }
    }

    /**
     * The directory where the module is written. Default is "build/distributions".
     *
     * @return the directory
     */
    @Internal
    public DirectoryProperty getDestinationDirectory() {
        return destinationDirectory;
    }

    /**
     * The base name of the module file. Default is the archivesName of the project.
     *
     * @return the property
     */
    @Internal
    public Property<String> getArchiveBaseName() {
        return archiveBaseName;
    }

    /**
     * An optional appendix of the module file name.
     *
     * @return the property
     */
    @Internal
    public Property<String> getArchiveAppendix() {
        return archiveAppendix;
    }

    /**
     * The version part of the module file name. Default is the project version.
     *
     * @return the property
     */
    @Internal
    public Property<String> getArchiveVersion() {
        return archiveVersion;
    }

    /**
     * An optional classifier of the module file name.
     *
     * @return the property
     */
    @Internal
    public Property<String> getArchiveClassifier() {
        return archiveClassifier;
    }

    /**
     * The file extension. Default is 'wasm' for the binary format and 'wat' for the text format.
     *
     * @return the property
     */
    @Internal
    public Property<String> getArchiveExtension() {
        return archiveExtension;
    }

    /**
     * The file name of the module. Default is [baseName]-[appendix]-[version]-[classifier].[extension]
     *
     * @return the property
     */
    @Internal
    public Property<String> getArchiveFileName() {
        return archiveFileName;
    }

    /**
     * The module file (*.wasm or *.wat).
     *
     * @return the file
     */
    @OutputFile
    public Provider<RegularFile> getArchiveFile() {
        return archiveFile;
    }

    /**
     * The JavaScript glue code file (*.wasm.js) which must be loaded in the browser or Node.js to use the module.
     *
     * @return the file
     */
    @OutputFile
    public Provider<RegularFile> getJavaScriptFile() {
        return javaScriptFile;
    }

    /**
     * The source map file (*.wasm.map). It is only written for the binary format with debug names.
     *
     * @return the file
     */
    @OutputFile
    public Provider<RegularFile> getSourceMapFile() {
        return sourceMapFile;
    }

    /**
     * The file name without extension like the compiler calculates it.
     *
     * @param name
     *            the file name
     * @return the name without the last extension
     */
    private static String baseName( String name ) {
        int idx = name.lastIndexOf( '.' );
        return idx > 0 ? name.substring( 0, idx ) : name;
    }

    /**
     * Run the compiler.
     */
    @TaskAction
    public void compile() {
        File output = getArchiveFile().get().getAsFile();
        output.getParentFile().mkdirs();

        try (WasmCompiler compiler = new WasmCompiler( compilerClasspath.getFiles(), getLogger() )) {
            for( File file : source.getAsFileTree().getFiles() ) {
                compiler.addFile( file );
            }
            for( File file : classpath.getFiles() ) {
                compiler.addLibrary( file );
            }
            // values can be any type in the Groovy DSL like: properties['DebugNames'] = true
            for( Map.Entry<String, ?> entry : props.entrySet() ) {
                compiler.setProperty( entry.getKey(), String.valueOf( entry.getValue() ) );
            }
            compiler.compile( format.get(), output );
        }
    }
}
