"""JetBrains PSI engine adapter (bridge-backed)."""

from __future__ import annotations

try:
    from executor.engines.jetbrains_base import JetBrainsEngineBase
except ModuleNotFoundError:  # pragma: no cover
    from engines.jetbrains_base import JetBrainsEngineBase


class JetBrainsPsiEngine(JetBrainsEngineBase):
    """JetBrains PSI adapter: move_class / rename_class / convert_java_to_kotlin.

    Transport, invocation, and response normalization are inherited from
    :class:`JetBrainsEngineBase`; only the result ``engine`` label differs.
    """

    engine_name = "psi"

    def adapter_label(self) -> str:
        return "PSI"
