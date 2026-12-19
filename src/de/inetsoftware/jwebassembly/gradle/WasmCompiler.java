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
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.logging.Level;

import org.gradle.api.GradleException;
import org.gradle.api.logging.Logger;

/**
 * A wrapper to the downloaded JWebAssembly compiler via reflection. The compiler is loaded in its own class loader so
 * that any compiler version can be used.
 *
 * @author Volker Berlin
 */
class WasmCompiler implements AutoCloseable {

    private final URLClassLoader classLoader;

    private final Logger         logger;

    private final Class<?>       jWebAssemblyClass;

    private final Object         instance;

    /**
     * Load the compiler.
     *
     * @param compilerClasspath
     *            the compiler jar file and its dependencies
     * @param logger
     *            the logger of the task
     */
    WasmCompiler( Collection<File> compilerClasspath, Logger logger ) {
        this.logger = logger;
        List<URL> urls = new ArrayList<>();
        try {
            for( File file : compilerClasspath ) {
                logger.info( "\tcompiler: " + file.getName() );
                urls.add( file.toURI().toURL() );
            }
        } catch( IOException ex ) {
            throw new GradleException( "Invalid compiler classpath: " + compilerClasspath, ex );
        }
        logger.debug( "\tcompiler: " + urls );
        classLoader = new URLClassLoader( urls.toArray( new URL[0] ) );
        try {
            jWebAssemblyClass = classLoader.loadClass( "de.inetsoftware.jwebassembly.JWebAssembly" );
            instance = jWebAssemblyClass.getConstructor().newInstance();
        } catch( Exception ex ) {
            close();
            throw new GradleException( "Can not load the JWebAssembly compiler from: " + compilerClasspath, ex );
        }
        configureLogging();
    }

    /**
     * Map the Gradle log level to the logger of the compiler.
     */
    private void configureLogging() {
        try {
            java.util.logging.Logger wasmLogger = (java.util.logging.Logger)jWebAssemblyClass.getField( "LOGGER" ).get( null );
            if( logger.isDebugEnabled() ) {
                wasmLogger.setLevel( Level.FINEST );
            } else if( logger.isInfoEnabled() ) {
                wasmLogger.setLevel( Level.INFO );
            } else if( !logger.isWarnEnabled() ) {
                wasmLogger.setLevel( Level.SEVERE );
            } else if( !logger.isLifecycleEnabled() ) {
                wasmLogger.setLevel( Level.WARNING );
            }
        } catch( Exception ex ) {
            // ignore, the field does not exist in version 0.1 of the compiler
        }
    }

    /**
     * Call a method of the compiler.
     *
     * @param name
     *            the method name
     * @param parameterTypes
     *            the parameter types
     * @param args
     *            the arguments
     */
    private void invoke( String name, Class<?>[] parameterTypes, Object... args ) {
        Method method;
        try {
            method = jWebAssemblyClass.getMethod( name, parameterTypes );
        } catch( NoSuchMethodException ex ) {
            throw new GradleException( "The used JWebAssembly compiler version does not support the method: " + name, ex );
        }
        try {
            method.invoke( instance, args );
        } catch( InvocationTargetException ex ) {
            Throwable target = ex.getTargetException();
            String msg = "WasmException".equals( target.getClass().getSimpleName() ) ? target.getMessage() : target.toString();
            logger.error( "> WASM compile failed with: " + msg );
            throw new GradleException( "WASM compile failed with: " + msg, target );
        } catch( IllegalAccessException ex ) {
            throw new GradleException( ex.toString(), ex );
        }
    }

    /**
     * Add a single class file or jar file to compile.
     *
     * @param file
     *            the file
     */
    void addFile( File file ) {
        logger.debug( "add file: " + file );
        invoke( "addFile", new Class<?>[] { File.class }, file );
    }

    /**
     * Add a single file as library to the compiler.
     *
     * @param file
     *            the file
     */
    void addLibrary( File file ) {
        logger.debug( "add library: " + file );
        invoke( "addLibrary", new Class<?>[] { File.class }, file );
    }

    /**
     * Set a property of the compiler.
     *
     * @param key
     *            the key
     * @param value
     *            the value
     */
    void setProperty( String key, String value ) {
        logger.debug( "property: " + key + " = " + value );
        invoke( "setProperty", new Class<?>[] { String.class, String.class }, key, value );
    }

    /**
     * Do the compiling. The compiler write also the JavaScript glue code and the source map next to the output file.
     *
     * @param format
     *            the output format
     * @param output
     *            the target file
     */
    void compile( OutputFormat format, File output ) {
        String method = format == OutputFormat.Binary ? "compileToBinary" : "compileToText";
        invoke( method, new Class<?>[] { File.class }, output );
    }

    /**
     * Release the class loader of the compiler.
     */
    @Override
    public void close() {
        try {
            classLoader.close();
        } catch( IOException ex ) {
            // ignore
        }
    }
}
