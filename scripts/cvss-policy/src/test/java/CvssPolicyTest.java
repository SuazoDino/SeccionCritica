import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.maven.plugin.MojoFailureException;
import org.junit.jupiter.api.Test;
import org.owasp.dependencycheck.maven.BaseDependencyCheckMojo;
import org.owasp.dependencycheck.maven.CheckMojo;
import org.owasp.dependencycheck.dependency.Dependency;
import org.owasp.dependencycheck.dependency.Vulnerability;
import io.github.jeremylong.openvulnerability.client.nvd.CvssV3;
import io.github.jeremylong.openvulnerability.client.nvd.CvssV3Data;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CvssPolicyTest {
    private void check(double score) throws Exception {
        var document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(Path.of("../../Prototipo/pom.xml").toFile());
        var nodes = document.getElementsByTagName("failBuildOnCVSS");
        assertEquals(2, nodes.getLength());
        assertEquals("11", nodes.item(1).getTextContent().trim(), "El segundo valor solo genera el reporte íntegro");
        var plugins = document.getElementsByTagName("plugin");
        String versionConfigurada = null;
        for (int i = 0; i < plugins.getLength(); i++) {
            var plugin = (org.w3c.dom.Element) plugins.item(i);
            var artifacts = plugin.getElementsByTagName("artifactId");
            if (artifacts.getLength() > 0 && artifacts.item(0).getTextContent().equals("dependency-check-maven")) {
                var versions = plugin.getElementsByTagName("version");
                if (versions.getLength() == 1) versionConfigurada = versions.item(0).getTextContent().trim();
            }
        }
        assertNotNull(versionConfigurada, "Debe existir una versión configurada del plugin");
        String jar = Path.of(CheckMojo.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .getFileName().toString();
        assertEquals("dependency-check-maven-" + versionConfigurada + ".jar", jar,
                "La prueba debe usar la versión configurada del plugin");
        float threshold = Float.parseFloat(nodes.item(0).getTextContent());
        assertEquals(7.0f, threshold);
        var mojo = new CheckMojo();
        Field field = BaseDependencyCheckMojo.class.getDeclaredField("failBuildOnCVSS");
        field.setAccessible(true);
        field.setFloat(mojo, threshold);
        var metric = mock(CvssV3.class);
        var data = mock(CvssV3Data.class);
        when(metric.getCvssData()).thenReturn(data);
        when(data.getBaseScore()).thenReturn(score);
        var vulnerability = new Vulnerability("CONTROLADO-NO-ES-CVE");
        vulnerability.setCvssV3(metric);
        var dependency = new Dependency();
        dependency.setFileName("ejemplo-ficticio.jar");
        dependency.addVulnerability(vulnerability);
        Method gate = BaseDependencyCheckMojo.class.getDeclaredMethod("checkForFailure", Dependency[].class);
        gate.setAccessible(true);
        try {
            gate.invoke(mojo, (Object) new Dependency[]{dependency});
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof MojoFailureException failure) throw failure;
            throw ex;
        }
    }
    @Test void menorQueSietePasa() throws Exception { assertDoesNotThrow(() -> check(6.9)); }
    @Test void sieteBloquea() { assertThrows(MojoFailureException.class, () -> check(7.0)); }
    @Test void mayorQueSieteBloquea() { assertThrows(MojoFailureException.class, () -> check(7.1)); }
}
