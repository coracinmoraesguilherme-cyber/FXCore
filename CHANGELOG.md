# Registro de modificações

## 3.2.0 (2026-12-29)
- Chat e times movidos para o mod FXChat 2.0.0.
- Mute e congelamento agora são aplicados também no chat normal e nos canais criados pelo próprio FXCore.
- `/fxs spy` removido (agora é `/fxchat spy`).
- Opções de time saíram do `core.json`.
- `gradlew` marcado como executável, para o GitHub Actions compilar.

## 3.1.0 (2026-12-29)
- Limpeza de itens e GiveBack movidos para o mod FXClearItems 2.0.0. Configurações e dados não mudam de lugar.
- A regra de proteção de mobs usada em `/fxcore lag` passou a ficar no próprio código de lag.
- `/fxcore reload` não recarrega mais a limpeza nem o GiveBack (use `/fxclear reload`).
- Corrigida a versão: o `neoforge.mods.toml` informava 2.0.2; agora usa a do `gradle.properties`.
- Removidos marcadores de conflito comentados no `gradle.properties`.
