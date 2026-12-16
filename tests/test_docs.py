"""The kernel options the app offers to copy are the ones in the kernel guide, byte for byte."""

import re
import unittest

from dstest import REPO


class KernelOptions(unittest.TestCase):
    def test_the_app_and_the_guide_agree(self):
        guide = (REPO / "Documentation/Kernel-Configuration.md").read_text()
        screen = (REPO / "Android/app/src/main/java/com/droidspaces/app/ui/screen/RequirementsScreen.kt").read_text()
        blocks = [b for b in re.findall(r"```makefile\n(.*?)\n```", guide, re.S) if b.startswith("# Droidspaces kernel options")]
        self.assertEqual(len(blocks), 2)
        self.assertEqual(re.findall(r'code = """(.*?)"""', screen, re.S), blocks)
        # The buttons beside them open the guide at a heading
        slugs = {re.sub(r"[^\w\- ]", "", h.lower()).replace(" ", "-") for h in re.findall(r"^#+ (.*)$", guide, re.M)}
        anchors = re.findall(r"Kernel-Configuration\.md#([\w-]+)", screen)
        self.assertEqual(len(anchors), 2)
        self.assertLessEqual(set(anchors), slugs)
