"""Comprobaciones de configuración; no sustituyen una ejecución de Actions."""
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path


ROOT = Path(__file__).resolve().parent.parent


class SecurityWorkflowTest(unittest.TestCase):
    def test_both_gates_keep_threshold_and_fail_on_error(self):
        root = ET.parse(ROOT / 'Prototipo/pom.xml').getroot()
        ns = {'m': 'http://maven.apache.org/POM/4.0.0'}
        plugins = root.findall('./m:build/m:plugins/m:plugin', ns)
        plugin = next(p for p in plugins if p.findtext('m:artifactId', namespaces=ns) == 'dependency-check-maven')
        config = plugin.find('m:configuration', ns)
        self.assertEqual('7.0', config.findtext('m:failBuildOnCVSS', namespaces=ns))
        self.assertEqual('true', config.findtext('m:failOnError', namespaces=ns))
        self.assertIsNone(config.find('m:suppressionFile', ns))
        self.assertIsNone(config.find('m:suppressionFiles', ns))
        profiles = root.findall('./m:profiles/m:profile', ns)
        approved = next(p for p in profiles if p.findtext('m:id', namespaces=ns) == 'seguridad-test-aprobada')
        self.assertIsNone(approved.find('m:activation', ns))
        self.assertEqual('${project.basedir}/config/propuesta-supresiones-test.xml',
                         approved.findtext('.//m:suppressionFile', namespaces=ns))

    def test_production_and_full_scans_are_both_required(self):
        workflow = (ROOT / '.github/workflows/ci.yml').read_text(encoding='utf-8')
        self.assertIn('-Ddependency-check.skipTestScope=true', workflow)
        self.assertIn('-Ddependency-check.skipTestScope=false', workflow)
        self.assertNotIn('propuesta-supresiones-test.xml', workflow)
        self.assertNotIn('continue-on-error', workflow)
        production = workflow.split('- name: Dependencias de producción y vulnerabilidades', 1)[1].split('- name:', 1)[0]
        test_gate = workflow.split('- name: Puerta de dependencias completas', 1)[1].split('- name:', 1)[0]
        self.assertNotIn('seguridad-test-aprobada', production)
        self.assertIn('-Pseguridad-test-aprobada', test_gate)
        self.assertIn('-Pseguridad-reporte', workflow)
        self.assertLess(workflow.index('Puerta de dependencias completas'),
                        workflow.index('Publicar JAR y checksum'))

    def test_proposal_is_limited_to_three_known_findings(self):
        root = ET.parse(ROOT / 'Prototipo/config/propuesta-supresiones-test.xml').getroot()
        ns = {'s': 'https://jeremylong.github.io/DependencyCheck/dependency-suppression.1.3.xsd'}
        entries = root.findall('s:suppress', ns)
        self.assertEqual(5, len(entries))
        pairs = {(e.findtext('s:cve', namespaces=ns), e.findtext('s:sha1', namespaces=ns)) for e in entries}
        self.assertEqual({
            ('CVE-2026-71290', '65c367c5802c3ad030ef79fef924296d8e4990f4'),
            ('CVE-2026-54399', '6cb5345bd550735be72fd0ece15bd2ca1ed27595'),
            ('CVE-2026-54428', '6cb5345bd550735be72fd0ece15bd2ca1ed27595'),
            ('CVE-2026-54399', '498f1e71fffc835edc3e9a42b3bcfcf2a804f0f4'),
            ('CVE-2026-54428', '498f1e71fffc835edc3e9a42b3bcfcf2a804f0f4'),
        }, pairs)
        self.assertTrue(all(e.get('until') == '2027-01-03Z' for e in entries))


if __name__ == '__main__':
    unittest.main()
