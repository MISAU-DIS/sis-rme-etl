#!/bin/sh
# Runs the ETL demo configuration named by startupFile in env.properties.
set -eu

script_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)

common_file="$script_dir/common.sh"

if [ ! -f "$common_file" ]; then
    echo "Error: common.sh not found at $common_file" >&2
    exit 1
fi

. "$common_file"

home_dir="$(resolve_home_dir)"

env_file="$home_dir/env.properties"

jar_file="$home_dir/app/sisrme-etl-api-1.0.jar"
logback_file="$home_dir/logback.xml"

[ -f "$env_file" ] || {
    echo "Error: env file not found: $env_file (copy env.template.properties to env.properties)" >&2
    exit 1
}

[ -f "$jar_file" ] || {
    echo "Error: jar file not found: $jar_file (copy the ETL API jar to the app directory)" >&2
    exit 1
}

. "$env_file"

: "${startupFile:?startupFile is not defined: uncomment one of the configurations listed in env.properties}"
: "${etlRootDir:=$home_dir}"
: "${logLevel:=WARN}"
: "${logLevelConfiguration:=WARN}"
: "${logLevelController:=WARN}"
: "${logLevelEngine:=WARN}"
: "${logLevelProcessor:=WARN}"
: "${logLevelDao:=WARN}"
: "${logLevelConnection:=WARN}"
: "${runInDebugMode:=false}"

case "$startupFile" in
    /*) conf_file="$startupFile" ;;
    *) conf_file="$home_dir/$startupFile" ;;
esac

[ -f "$conf_file" ] || {
    echo "Error: config file not found: $conf_file" >&2
    exit 1
}

# The connector modules (app/connectors/*.jar) are added to the classpath
case "$(uname -s)" in
    CYGWIN*|MINGW*|MSYS*) cp_separator=";" ;;
    *) cp_separator=":" ;;
esac

echo "Demo home: $etlRootDir"
echo "Using startupFile: $conf_file"
echo "Log level: $logLevel"

java_opts="
-Dlog.level=$logLevel
-Dlog.level.configuration=$logLevelConfiguration
-Dlog.level.controller=$logLevelController
-Dlog.level.engine=$logLevelEngine
-Dlog.level.processor=$logLevelProcessor
-Dlog.level.dao=$logLevelDao
-Dlog.level.connection=$logLevelConnection
"

debug_opts=""

if [ "$runInDebugMode" = "true" ]; then
    debug_opts="
    -Xdebug
    -Xrunjdwp:transport=dt_socket,server=y,suspend=n,address=*:8009
    "

    echo "Starting JVM in DEBUG mode on port 8009..."
fi

java \
    $java_opts \
    $debug_opts \
    "-Dlogback.configurationFile=$logback_file" \
    "-Detl.env.file=$env_file" \
    "-DetlRootDir=$etlRootDir" \
    -cp "$jar_file$cp_separator$home_dir/app/connectors/*" \
    org.openmrs.module.epts.etl.Main \
    "$conf_file"
