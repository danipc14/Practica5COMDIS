#!/bin/sh
# arranca un cliente del chat (pregunta la ip del servidor, Enter = localhost)
cd "$(dirname "$0")" && ./mvnw -q compile exec:exec@cliente
