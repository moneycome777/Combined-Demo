#!/bin/bash

set -e

echo "Starting build process..."

# Create necessary directories
mkdir -p /app/.m2/repository
mkdir -p target

# Copy local repository if it exists
if [ -d "local-repo" ]; then
    echo "Copying local repository..."
    cp -r local-repo/* /app/.m2/repository/
fi

# Run Maven with detailed logging
echo "Running Maven build..."
mvn clean package \
    -DskipTests \
    -Dmaven.test.skip=true \
    -Dmaven.javadoc.skip=true \
    -Dmaven.repo.local=/app/.m2/repository \
    -Dorg.slf4j.simpleLogger.log.org.apache.maven.cli.transfer.Slf4jMavenTransferListener=WARN \
    -Dorg.slf4j.simpleLogger.log.org.apache.maven.lifecycle.internal.LifecycleStarter=DEBUG \
    -Dorg.slf4j.simpleLogger.log.org.apache.maven.DefaultMaven=DEBUG \
    -Dorg.slf4j.simpleLogger.log.org.apache.maven.plugin.internal.PluginDependenciesResolver=DEBUG

# Check if build was successful
if [ $? -eq 0 ]; then
    echo "Build completed successfully!"
    ls -la target/
else
    echo "Build failed!"
    exit 1
fi 