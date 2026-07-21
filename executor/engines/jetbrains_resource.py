"""JetBrains resource engine adapter (bridge-backed)."""

from __future__ import annotations

try:
    from executor.engines.jetbrains_base import JetBrainsEngineBase
except ModuleNotFoundError:  # pragma: no cover
    from engines.jetbrains_base import JetBrainsEngineBase


class JetBrainsResourceEngine(JetBrainsEngineBase):
    """JetBrains resource adapter: rename_resource / rename_id.

    Transport, invocation, and response normalization are inherited from
    :class:`JetBrainsEngineBase`; only the result ``engine`` label differs.
    """

    engine_name = "resource"

    def adapter_label(self) -> str:
        return "Resource"
