"""PATCH26 regression test for the incompatible GameActivity/LinearLayout call."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

def test_gameactivity_creates_text_badge_without_passing_activity_as_linearlayout():
    game = (ROOT / "android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java").read_text(encoding="utf-8")
    mobile_ui = (ROOT / "android/app/src/main/java/org/goldenballoon/mobile/MobileUi.java").read_text(encoding="utf-8")
    assert "static TextView text(LinearLayout box, String label, int size)" in mobile_ui
    assert "romVersionBadge=new TextView(this)" in game
    assert "romVersionBadge.setText(RomBuildInfo.indicator(selectedRomBuild))" in game
    assert "romVersionBadge=MobileUi.text(this," not in game
