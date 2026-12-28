"""Check authored campfire names without reading Minecraft assets or running the generator."""
import json
import re
import unittest
import generate_spirit_campfire_assets as generator


class CampfireAssetNamesTest(unittest.TestCase):
    def test_generator_targets_only_current_registry_ids(self):
        enum = (generator.ROOT / 'src/main/java/com/goodcontent/spiritshardtrading/spirit/SpiritKind.java').read_text()
        declaration = re.search(r'public enum SpiritKind\s*\{([^;]+);', enum).group(1)
        kinds = tuple(part.strip().lower() for part in declaration.split(','))
        self.assertEqual(kinds, generator.KINDS)
        expected = {'spirit_shard_trading:' + kind + '_campfire' for kind in kinds}
        for name in ('data/minecraft/tags/blocks/campfires.json', 'data/minecraft/tags/blocks/mineable/axe.json',
                     'data/spirit_shard_trading/tags/blocks/spirit_campfires.json'):
            values = json.loads((generator.RES / name).read_text())['values']
            self.assertEqual(expected, {value for value in values if value.startswith('spirit_shard_trading:')})
