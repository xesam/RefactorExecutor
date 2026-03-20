# IDE Daemon Mode (Option 1)

This mode runs a bridge daemon inside Android Studio/IntelliJ process and lets executor call it via socket.

## Port

- default: `17321`
- transport: plain TCP, one JSON request per line, one JSON response per line

## IDE-side actions

After plugin is loaded, use actions:

- `Refactor Executor: Start Bridge Daemon`
- `Refactor Executor: Bridge Daemon Status`
- `Refactor Executor: Stop Bridge Daemon`

The daemon is also auto-started on IDE startup by `BridgeStartupActivity`.

## Executor-side usage

```bash
python3 executor/cli.py docs/examples/plan-sandbox-phase1.json \
  --mode preview \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-endpoint-host 127.0.0.1 \
  --jetbrains-endpoint-port 17321
```

## Notes

- Endpoint mode takes precedence over `--jetbrains-bridge-cmd` when host+port are provided.
- Current handlers still return `IDE_API_UNAVAILABLE` until B3/B4 real API wiring is implemented.

## Plugin update workflow (no manual reinstall loop)

Use one command from repo root:

```bash
tools/build_and_install_plugin.sh
```

This script will:

1. bump plugin patch version (`refactor-bridge-plugin/gradle.properties`),
2. build plugin zip via `refactor-bridge-plugin/gradlew`,
3. install to Android Studio plugin directory (auto-detected on macOS/Linux).

After install, restart Android Studio once so the new plugin build is loaded.

To run the full verification loop automatically (including restart + socket smoke):

```bash
tools/update_plugin_and_verify.sh
```

This full loop includes executor endpoint E2E preview check by default.
If you only want daemon smoke check: `tools/update_plugin_and_verify.sh --without-executor`.
