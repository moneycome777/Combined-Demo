#!/bin/bash

echo "Starting build debug process..."

# Check Java version
echo "Java version:"
java -version

# Check Maven version
echo "Maven version:"
mvn -version

# Check available memory
echo "Available memory:"
free -h

# Check disk space
echo "Disk space:"
df -h

# Run Maven with debug output
echo "Running Maven build with debug output..."
mvn clean package -DskipTests -Dmaven.test.skip=true -Dmaven.javadoc.skip=true -X

# Check build artifacts
echo "Checking build artifacts..."
ls -la target/

# Check Maven repository
echo "Checking Maven repository..."
ls -la ~/.m2/repository/com/alipayplus/

echo "Debug process completed." 