#!/bin/sh
# arranca el servidor del chat (pregunta la ip de esta maquina, Enter = localhost)
cd "$(dirname "$0")" && ./mvnw -q compile exec:exec@servidor
