#!/bin/bash

# Check if JAR file exists in the same directory as this script
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
JAR_FILE="${SCRIPT_DIR}/mediawiki-cli-1.0.2.jar"

if [ ! -f "$JAR_FILE" ]; then
    echo "Error: JAR file not found: $JAR_FILE"
    exit 1
fi

# Check if credentials file exists in current working directory
if [ ! -f "CREDENTIALS.txt" ]; then
    echo "Creating default CREDENTIALS.txt file..."
    echo "site=https://www.linzwiki.at/" > CREDENTIALS.txt
fi

# Run the Java command with all arguments
java -jar "$JAR_FILE" "$@"
