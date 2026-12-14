import hashlib
import json
import io
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
import zipfile
import package_updates as u


class Updates(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        state = patch.multiple(u, _root=None, _active={}, _results={}, _note='', NAMES=['certifi'])
        state.start()
        self.addCleanup(state.stop)
        u.bootstrap(temp.name)

    def wheel(self, extra=None, deps=''):
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, 'w') as z:
            z.writestr('certifi/__init__.py', '')
            z.writestr('certifi-2099.1.dist-info/METADATA', 'Name: certifi\nVersion: 2099.1\n'+deps)
            if extra:
                z.writestr(extra, '')
        data = buf.getvalue()
        wheel = dict(url='https://files.pythonhosted.org/test',filename='certifi-2099.1-py3-none-any.whl',
                     digests=dict(sha256=hashlib.sha256(data).hexdigest()))
        return data, wheel

    def test_stage_and_restore(self):
        data, wheel = self.wheel()
        with patch.object(u,'fetch',side_effect=[json.dumps(dict(info=dict(version='2099.1'),urls=[wheel])),data]):
            result = json.loads(u.run('update'))
        self.assertTrue(result['pending'])
        self.assertEqual(u._active,{})
        self.assertIn('2099.1',result['rows'][0]['status'])
        u.run('restore')
        self.assertEqual(json.loads((self.root/'pending').read_text()),{})

    def test_fail_closed(self):
        data,wheel = self.wheel()
        with patch.object(u,'fetch',return_value=data+b'!'), self.assertRaisesRegex(ValueError,'SHA-256'):
            u.install('certifi','2099.1',wheel)
        for file in ['certifi/../../escape','certifi/lib.so','other/__init__.py','certifi/hook.pth']:
            data,wheel = self.wheel(file)
            with patch.object(u,'fetch',return_value=data), self.assertRaises(ValueError):
                u.install('certifi','2099.1',wheel)
        self.assertFalse((self.root/'pending').exists())

    def test_dependencies(self):
        u.validate({})
        with self.assertRaisesRegex(ValueError,'requires'):
            u.validate({'certifi':dict(version='2099.1',deps=['requests>9000'])})

    def test_host(self):
        with self.assertRaises(ValueError):
            u.fetch('https://files.pythonhosted.org.example.com/x','files.pythonhosted.org',5)

    def test_interrupted_start(self):
        (self.root/'starting').touch()
        u.write('pending',{'certifi':{}})
        u._root = None
        u.bootstrap(str(self.root))
        self.assertIn('interrupted',u._note)
        self.assertFalse((self.root/'pending').exists())
