#!/bin/bash

# Check if JAR file exists
if [ ! -f "target/mediawiki-cli-0.0.1-SNAPSHOT-jar-with-dependencies.jar" ]; then
    echo "Building the project..."
    mvn clean package
    if [ $? -ne 0 ]; then
        echo "Build failed"
        exit 1
    fi
fi

# Check if credentials file exists
if [ ! -f "CREDENTIALS.txt" ]; then
    echo "Creating default CREDENTIALS.txt file..."
    echo "site=https://www.linzwiki.at/" > CREDENTIALS.txt
fi

# Run the Java command with all arguments
java -jar target/mediawiki-cli-0.0.1-SNAPSHOT-jar-with-dependencies.jar "$@"
