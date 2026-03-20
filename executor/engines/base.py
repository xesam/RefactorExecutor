"""Base engine interfaces."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Protocol


@dataclass
class ExecuteContext:
    mode: str


class RefactorEngine(Protocol):
    """Engine contract for atomic non-composite operations."""

    def execute(self, op: dict[str, Any], context: ExecuteContext) -> dict[str, Any]:
        """Execute one operation and return operation result payload."""

