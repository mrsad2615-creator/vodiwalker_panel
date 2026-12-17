#!/usr/bin/env python3
import pathlib
import unittest
import zipfile

import build_standalone as standalone


class StandaloneTests(unittest.TestCase):
    def snippet(self, name):
        return standalone.snippet(name + '.smali')

    def test_fallback_has_home_and_messenger(self):
        value = self.snippet('StandaloneShortcuts')
        self.assertIn('standalone-home', value)
        self.assertIn('standalone-messenger', value)
        self.assertIn('0x7f080137', value)
        self.assertIn('0x7f080573', value)
        self.assertIn('setImageResource(II)V', self.snippet('itemIcon'))
        self.assertIn(':standalone_icon_error', self.snippet('itemIcon'))
        self.assertIn('StaticCode;->Messenger', value)
        self.assertIn('StaticCode;->Home', value)

    def test_cache_fallback_timeout_and_request_guard(self):
        value = self.snippet('getShortcuts')
        for part in ('getShortcuts()Ljava/util/ArrayList', 'sanitize(', 'fallback()', 'timeout(JLjava/util/concurrent/TimeUnit;)', '0xc', ':request_error', ':age_error'):
            self.assertIn(part, value)
        self.assertIn('if-gez v6, :request', value)
        self.assertIn('if-eqz v3, :return', value)

    def test_remote_output_and_selection_are_safe(self):
        value = self.snippet('onNext')
        for part in ('StandaloneShortcuts;->output(', 'isEmpty()Z', 'if-nez v0, :return', 'position(', 'if-ltz v2, :default', 'if-ge v2, v3, :default', '$$ExternalSyntheticLambda2'):
            self.assertIn(part, value)
        self.assertIn('if-ltz v2, :default', value)

    def test_selection_bounds_and_dynamic_messenger(self):
        self.assertIn('if-gez p1, :valid', self.snippet('selectPosition'))
        self.assertIn('if-lt p1, v1, :get', self.snippet('selectPosition'))
        self.assertIn('if-ltz v0, :default', self.snippet('initialSelection'))
        self.assertIn('if-lt v0, v2, :select', self.snippet('initialSelection'))
        value = self.snippet('messengerSelected')
        self.assertIn('if-gez v1, :valid', value)
        self.assertIn('if-eq v0, v1, :initial', value)

    def test_adapter_rows_are_enabled(self):
        value = self.snippet('tabsEnabled')
        self.assertIn('const/4 p1, 0x1', value)
        self.assertIn('return p1', value)

    def test_independent_package_is_allowed_through_signature_gate(self):
        value = self.snippet('signatureGate')
        self.assertIn('ir.medu.shad.graphics', value)
        self.assertIn('applicationContext:Landroid/content/Context;\n    if-eqz v1, :fallback\n    goto :package\n    :fallback\n    sget-object v1, Lorg/rbmain/messenger/ApplicationLoader;->applicationActivity', value)
        self.assertIn(':package\n    if-eqz v1, :signature', value)
        self.assertIn('if-eqz v2, :signature', value)
        self.assertIn('e2f5cf10c6c6b7dde85985d87e9fe79e', value)
        self.assertIn('f7921b1cc89cfac2a2a6a6632c2a79d8', value)

    def test_optional_telemetry_and_official_update_are_isolated(self):
        source = pathlib.Path(standalone.__file__).read_text(encoding='utf-8')
        self.assertIn(':try_start_standalone_telemetry', source)
        self.assertIn(':standalone_telemetry_error', source)
        self.assertIn('goto :cond_2', source)
        self.assertIn('standalone official update prompt', source)

    def test_probe_skips_fresh_install_intro_to_reach_auth(self):
        source = (pathlib.Path(standalone.__file__).parent / 'standalone-runtime/RuntimeProbe.java').read_text(encoding='utf-8')
        self.assertIn('intent.putExtra("fromIntro", true)', source)
        self.assertIn('getActionBarLayout', source)

    def test_probe_waits_for_focus_and_sends_real_touch_events(self):
        source = (pathlib.Path(standalone.__file__).parent / 'standalone-runtime/RuntimeProbe.java').read_text(encoding='utf-8')
        for value in ('activity.hasWindowFocus()', 'getScrollState', 'getItemAnimator', 'InputDevice.SOURCE_TOUCHSCREEN',
                      'SystemClock.sleep(100)', 'touch_hit', 'capture("home")', 'selection_after_touch', 'focus_activity',
                      'tab_shown', 'accessibility_package', 'FLAG_ACTIVITY_REORDER_TO_FRONT', 'accessibility_windows',
                      'visible_dialog', 'dismissChangelog()', 'changelog_dismissed', 'ACTION_CLICK', 'popup_version_after_launch'):
            self.assertIn(value, source)
        self.assertNotIn('executeShellCommand("uiautomator', source)
        driver = (pathlib.Path(standalone.__file__).parent / 'standalone-runtime/run.py').read_text(encoding='utf-8')
        self.assertIn("for state in ('changelog', 'focus', 'home', 'touch', 'messenger')", driver)
        self.assertIn("'exec-out' if extension == 'png'", driver)

    def test_invalid_drawable_stubs_use_same_resource_png(self):
        with zipfile.ZipFile(standalone.BASELINE) as archive:
            original = archive.read('resources.arsc')
            patched, edits = standalone.repair_drawable_placeholders(original, archive)
        self.assertEqual(len(original), len(patched))
        self.assertEqual(len(edits), 69)
        by_name = {edit['resource']: edit for edit in edits}
        for name in ('ic_home', 'ic_chat_outline', 'ic_login_logo'):
            self.assertTrue(by_name[name]['old'].endswith('.xml'))
            self.assertTrue(by_name[name]['new'].endswith('.png'))
        self.assertEqual(by_name['ic_home']['old'], 'res/AyR.xml')
        self.assertEqual(by_name['ic_chat_outline']['old'], 'res/uCv.xml')
        self.assertEqual(by_name['ic_home']['new'], 'res/ccp.png')
        self.assertEqual(by_name['ic_chat_outline']['new'], 'res/Qez.png')
        self.assertEqual(by_name['ic_login_logo']['new'], 'res/Vpp.png')

    def test_method_replacement_is_exact(self):
        source = '.method private foo()V\n    return-void\n.end method\n.method private bar()V\n    return-void\n.end method'
        changed = standalone.method(source, 'foo', '.method private foo()V\n    nop\n.end method')
        self.assertIn('nop', changed)
        self.assertIn('.method private bar()V', changed)
        with self.assertRaises(ValueError): standalone.method(source, 'missing', '')


if __name__ == '__main__': unittest.main()
