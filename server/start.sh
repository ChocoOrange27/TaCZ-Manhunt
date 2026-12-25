#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ -n "${JAVA_HOME:-}" ]; then JAVA="$JAVA_HOME/bin/java"; else JAVA=java; fi
echo 'TaCZ Manhunt - Minecraft 1.21.1 - Please use Java 21'
"$JAVA" -version
exec "$JAVA" @user_jvm_args.txt @libraries/net/neoforged/neoforge/21.1.268/unix_args.txt nogui "$@"
