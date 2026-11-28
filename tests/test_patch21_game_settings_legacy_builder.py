"""Regression guard for the PATCH21 GameSettings.java cannot-find-symbol failure."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def test_legacy_panel_builder_is_declared_where_used():
    source = (ROOT / "android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java").read_text(encoding="utf-8")
    assert source.count("buildLegacyPanel(legacyPanel);") == 1
    signature = "private void buildLegacyPanel(LinearLayout panel)"
    assert source.count(signature) == 1
    start = source.index(signature)
    end = source.index("\n    }", start) + len("\n    }")
    body = source[start:end]
    assert "LegacyModManager.requirementDetails()" in body
    assert "game::importLegacyPatch" in body
    assert "confirmDeactivateLegacy()" in body
    assert "legacyModsList=MobileUi.column(game)" in body
