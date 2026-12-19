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

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.plugins.BasePlugin;
import org.gradle.api.plugins.BasePluginExtension;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;

/**
 * The WASM Gradle Plugin class.
 *
 * @author Volker Berlin
 */
public class WasmPlugin implements Plugin<Project> {

    /**
     * The name of the configuration with the compiler dependency.
     */
    static final String CONFIGURATION_NAME = "wasmCompiler";

    /**
     * The name of the task.
     */
    static final String TASK_NAME          = "wasm";

    /**
     * The Maven coordinates of the compiler without version.
     */
    static final String COMPILER_MODULE    = "de.inetsoftware:jwebassembly-compiler";

    /**
     * {@inheritDoc}
     */
    @Override
    public void apply( Project project ) {
        project.getPluginManager().apply( JavaPlugin.class );
        SourceSet main = project.getExtensions().getByType( JavaPluginExtension.class ).getSourceSets().getByName( SourceSet.MAIN_SOURCE_SET_NAME );
        BasePluginExtension base = project.getExtensions().getByType( BasePluginExtension.class );

        // Creates the configuration with the compiler
        Configuration config = project.getConfigurations().create( CONFIGURATION_NAME );
        config.setVisible( false );
        config.setTransitive( true );
        config.setCanBeConsumed( false );
        config.setDescription( "The JWebAssembly compiler dependency." );

        TaskProvider<WasmTask> wasm = project.getTasks().register( TASK_NAME, WasmTask.class, task -> {
            task.setDescription( "Compiles the main classes to a WebAssembly module with JavaScript glue code." );
            task.setGroup( BasePlugin.BUILD_GROUP );
            task.from( main.getOutput().getClassesDirs() ); // only classes, not resources
            task.getClasspath().from( main.getCompileClasspath() );
            task.compilerClasspath().from( config );

            // the same naming conventions like the archive tasks
            task.getDestinationDirectory().convention( base.getDistsDirectory() );
            task.getArchiveBaseName().convention( base.getArchivesName() );
            task.getArchiveVersion().convention( project.provider( () -> {
                String version = String.valueOf( project.getVersion() );
                return Project.DEFAULT_VERSION.equals( version ) ? null : version;
            } ) );
        } );

        // the compiler version can be configured in the task, the dependency is created lazy on resolving
        config.defaultDependencies( dependencies -> {
            String notation = compilerNotation( wasm.get().getCompilerVersion().getOrElse( "+" ) );
            dependencies.add( project.getDependencies().create( notation ) );
        } );

        project.getTasks().named( BasePlugin.ASSEMBLE_TASK_NAME ).configure( assemble -> assemble.dependsOn( wasm ) );
    }

    /**
     * Get the dependency notation of the compiler.
     *
     * @param compilerVersion
     *            a version like '+', '0.4' or full coordinates like 'com.github.i-net-software:jwebassembly:master-SNAPSHOT'
     * @return the notation
     */
    static String compilerNotation( String compilerVersion ) {
        if( compilerVersion == null || compilerVersion.trim().isEmpty() ) {
            compilerVersion = "+";
        }
        return compilerVersion.contains( ":" ) ? compilerVersion : COMPILER_MODULE + ":" + compilerVersion;
    }
}
