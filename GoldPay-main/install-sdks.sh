#!/bin/bash

# Create necessary directories
mkdir -p local-repo/com/alipayplus/mpp-server-sdk/1.2.1.20240506
mkdir -p local-repo/com/alipayplus/mpp-server-sdk-framework/1.2.1.20240506

# Install mpp-server-sdk
mvn install:install-file \
    -Dfile=libs/mpp-server-sdk-1.2.1.20240506.jar \
    -DgroupId=com.alipayplus \
    -DartifactId=mpp-server-sdk \
    -Dversion=1.2.1.20240506 \
    -Dpackaging=jar \
    -DlocalRepositoryPath=local-repo

# Install mpp-server-sdk-framework
mvn install:install-file \
    -Dfile=libs/mpp-server-sdk-framework-1.2.1.20240506.jar \
    -DgroupId=com.alipayplus \
    -DartifactId=mpp-server-sdk-framework \
    -Dversion=1.2.1.20240506 \
    -Dpackaging=jar \
    -DlocalRepositoryPath=local-repo

echo "SDKs installed successfully!" 