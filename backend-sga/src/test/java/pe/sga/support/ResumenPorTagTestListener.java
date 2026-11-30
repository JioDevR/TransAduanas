package pe.sga.support;

import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.TestSource;
import org.junit.platform.engine.TestTag;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Listener JUnit Platform que genera al final de cada ejecución un resumen
 * detallado por @Tag indicando qué pruebas se ejecutaron y si pasaron o fallaron.
 */
public class ResumenPorTagTestListener implements TestExecutionListener {

    private enum Estado { OK, FAIL, SKIP }

    private record RegistroPrueba(
            String tag,
            String clase,
            String metodo,
            String displayName,
            Estado estado,
            long duracionMs,
            String errorMensaje
    ) {}

    private volatile TestPlan testPlan;
    private final Map<String, Long> iniciosNs = new ConcurrentHashMap<>();
    private final List<RegistroPrueba> registros = Collections.synchronizedList(new ArrayList<>());

    @Override
    public void testPlanExecutionStarted(TestPlan testPlan) {
        this.testPlan = testPlan;
        this.iniciosNs.clear();
        this.registros.clear();
    }

    @Override
    public void executionStarted(TestIdentifier testIdentifier) {
        if (testIdentifier.isTest()) {
            iniciosNs.put(testIdentifier.getUniqueId(), System.nanoTime());
        }
    }

    @Override
    public void executionSkipped(TestIdentifier testIdentifier, String reason) {
        if (testIdentifier.isTest()) {
            registrar(testIdentifier, Estado.SKIP, 0L, reason);
        }
    }

    @Override
    public void executionFinished(TestIdentifier testIdentifier, TestExecutionResult result) {
        if (!testIdentifier.isTest()) {
            return;
        }
        Long start = iniciosNs.remove(testIdentifier.getUniqueId());
        long ms = start != null ? Math.max(0L, (System.nanoTime() - start) / 1_000_000L) : 0L;

        Estado estado = switch (result.getStatus()) {
            case SUCCESSFUL -> Estado.OK;
            case FAILED -> Estado.FAIL;
            case ABORTED -> Estado.SKIP;
        };
        String errorMsg = result.getThrowable()
                .map(t -> t.getClass().getSimpleName() + (t.getMessage() != null ? ": " + t.getMessage() : ""))
                .orElse(null);

        registrar(testIdentifier, estado, ms, errorMsg);
    }

    private void registrar(TestIdentifier id, Estado estado, long duracionMs, String errorMsg) {
        Set<String> tags = resolverTags(id);
        String clase = resolverClase(id);
        String metodo = resolverMetodo(id);
        String display = id.getDisplayName();

        for (String tag : tags) {
            registros.add(new RegistroPrueba(tag, clase, metodo, display, estado, duracionMs, errorMsg));
        }
    }

    private Set<String> resolverTags(TestIdentifier id) {
        Set<String> tags = new LinkedHashSet<>();
        for (TestTag t : id.getTags()) {
            tags.add(t.getName());
        }
        if (tags.isEmpty() && testPlan != null) {
            Optional<TestIdentifier> parent = testPlan.getParent(id);
            while (parent.isPresent()) {
                for (TestTag t : parent.get().getTags()) {
                    tags.add(t.getName());
                }
                parent = testPlan.getParent(parent.get());
            }
        }
        if (tags.isEmpty()) {
            tags.add("sin-tag");
        }
        return tags;
    }

    private String resolverClase(TestIdentifier id) {
        Optional<TestSource> src = id.getSource();
        if (src.isPresent() && src.get() instanceof MethodSource ms) {
            String full = ms.getClassName();
            int lastDot = full.lastIndexOf('.');
            return lastDot >= 0 ? full.substring(lastDot + 1) : full;
        }
        if (testPlan != null) {
            return testPlan.getParent(id).map(TestIdentifier::getDisplayName).orElse("Desconocida");
        }
        return "Desconocida";
    }

    private String resolverMetodo(TestIdentifier id) {
        Optional<TestSource> src = id.getSource();
        if (src.isPresent() && src.get() instanceof MethodSource ms) {
            return ms.getMethodName();
        }
        return id.getDisplayName();
    }

    @Override
    public void testPlanExecutionFinished(TestPlan testPlan) {
        if (registros.isEmpty()) {
            return;
        }

        Map<String, List<RegistroPrueba>> porTag = new TreeMap<>();
        synchronized (registros) {
            for (RegistroPrueba r : registros) {
                porTag.computeIfAbsent(r.tag(), k -> new ArrayList<>()).add(r);
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("\n================================================================================\n");
        sb.append("RESUMEN DE EJECUCION DE PRUEBAS POR TAG\n");
        sb.append("================================================================================\n");
        sb.append(String.format("%-16s | %-6s | %-6s | %-6s | %-6s | %-10s%n",
                "TAG", "TOTAL", "OK", "FAIL", "SKIP", "TIEMPO"));
        sb.append("--------------------------------------------------------------------------------\n");

        for (Map.Entry<String, List<RegistroPrueba>> entry : porTag.entrySet()) {
            String tag = entry.getKey();
            List<RegistroPrueba> lista = entry.getValue();
            long ok = lista.stream().filter(r -> r.estado() == Estado.OK).count();
            long fail = lista.stream().filter(r -> r.estado() == Estado.FAIL).count();
            long skip = lista.stream().filter(r -> r.estado() == Estado.SKIP).count();
            long totalMs = lista.stream().mapToLong(RegistroPrueba::duracionMs).sum();
            sb.append(String.format("%-16s | %-6d | %-6d | %-6d | %-6d | %d ms%n",
                    tag, lista.size(), ok, fail, skip, totalMs));
        }

        for (Map.Entry<String, List<RegistroPrueba>> entry : porTag.entrySet()) {
            String tag = entry.getKey();
            List<RegistroPrueba> lista = entry.getValue();
            sb.append("\n--- [TAG: ").append(tag).append("] (").append(lista.size()).append(" pruebas) ---\n");

            Map<String, List<RegistroPrueba>> porClase = new TreeMap<>();
            for (RegistroPrueba r : lista) {
                porClase.computeIfAbsent(r.clase(), k -> new ArrayList<>()).add(r);
            }

            for (Map.Entry<String, List<RegistroPrueba>> clsEntry : porClase.entrySet()) {
                sb.append("  * ").append(clsEntry.getKey()).append('\n');
                List<RegistroPrueba> ordenados = new ArrayList<>(clsEntry.getValue());
                ordenados.sort(Comparator.comparing(RegistroPrueba::displayName).thenComparing(RegistroPrueba::metodo));
                for (RegistroPrueba r : ordenados) {
                    String etiquetaEstado = switch (r.estado()) {
                        case OK -> "[OK]  ";
                        case FAIL -> "[FAIL]";
                        case SKIP -> "[SKIP]";
                    };
                    String titulo = r.displayName().equals(r.metodo()) || r.displayName().equals(r.metodo() + "()")
                            ? r.metodo()
                            : r.metodo() + " -> " + r.displayName();
                    sb.append(String.format("      %s %s (%d ms)%n", etiquetaEstado, titulo, r.duracionMs()));
                    if (r.errorMensaje() != null && !r.errorMensaje().isBlank()) {
                        sb.append("             Motivo: ").append(r.errorMensaje().replace('\n', ' ')).append('\n');
                    }
                }
            }
        }
        sb.append("================================================================================\n");

        String reporte = sb.toString();
        System.out.print(reporte);
        System.out.flush();

        try {
            Path destino = Paths.get("target", "surefire-reports", "resumen-por-tag.txt");
            Files.createDirectories(destino.getParent());
            Files.writeString(destino, reporte, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // No bloquear la ejecución si no se puede escribir el archivo auxiliar
        }
    }
}
