package pe.sga.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;
import pe.sga.exception.BadRequestException;
import pe.sga.exception.ResourceNotFoundException;
import pe.sga.service.impl.LocalStorageServiceImpl;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unitaria")
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias de LocalStorageServiceImpl")
class LocalStorageServiceImplTest {

    @TempDir
    Path tempDir;

    private LocalStorageServiceImpl storageService;

    @BeforeEach
    void setUp() {
        storageService = new LocalStorageServiceImpl();
        ReflectionTestUtils.setField(storageService, "uploadDir", tempDir.toString());
        storageService.init();
    }

    @Test
    @DisplayName("init crea el directorio raíz si no existe")
    void init_directorioNoExistente_creaDirectorio() {
        Path nestedRoot = tempDir.resolve("nested/uploads");
        LocalStorageServiceImpl nestedService = new LocalStorageServiceImpl();
        ReflectionTestUtils.setField(nestedService, "uploadDir", nestedRoot.toString());

        nestedService.init();

        assertThat(Files.isDirectory(nestedRoot)).isTrue();
    }

    @Test
    @DisplayName("init lanza RuntimeException si uploadDir apunta a un archivo existente")
    void init_uploadDirEsArchivo_lanzaRuntimeException() throws IOException {
        Path existingFile = Files.createFile(tempDir.resolve("no-es-directorio.txt"));
        LocalStorageServiceImpl badService = new LocalStorageServiceImpl();
        ReflectionTestUtils.setField(badService, "uploadDir", existingFile.toString());

        assertThatThrownBy(badService::init)
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("almacenamiento");
    }

    @Test
    @DisplayName("store en raíz guarda archivo con UUID y extensión en minúsculas")
    void store_archivoValidoEnRaiz_guardaYRetornaRutaRelativa() throws IOException {
        byte[] content = "contenido PDF de prueba".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "Factura_001.PDF", "application/pdf", content);

        String storedPath = storageService.store(file);

        assertThat(storedPath).endsWith(".pdf");
        assertThat(storedPath).doesNotContain("/");
        Path diskFile = tempDir.resolve(storedPath);
        assertThat(Files.exists(diskFile)).isTrue();
        assertThat(Files.readAllBytes(diskFile)).isEqualTo(content);
    }

    @Test
    @DisplayName("store con subruta normaliza barras y guarda dentro del subdirectorio")
    void store_conSubpath_guardaEnSubdirectorioYNormalizaRuta() throws IOException {
        byte[] content = "voucher".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "sinextension", "application/octet-stream", content);

        String storedPath = storageService.store(file, "/expedientes/2026/");

        assertThat(storedPath).startsWith("expedientes/2026/");
        assertThat(storedPath).doesNotContain("\\");
        Path diskFile = tempDir.resolve(storedPath);
        assertThat(Files.exists(diskFile)).isTrue();
        assertThat(Files.readAllBytes(diskFile)).isEqualTo(content);
    }

    @Test
    @DisplayName("store con archivo nulo o vacío lanza BadRequestException")
    void store_archivoNuloOVacio_lanzaBadRequest() {
        MockMultipartFile emptyFile = new MockMultipartFile("file", "vacio.txt", "text/plain", new byte[0]);

        assertThatThrownBy(() -> storageService.store(null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storageService.store(emptyFile))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("store rechaza path traversal en nombre de archivo y en subruta")
    void store_pathTraversal_lanzaBadRequest() {
        MockMultipartFile traversalName = new MockMultipartFile(
                "file", "../../etc/passwd", "text/plain", "hack".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile normalFile = new MockMultipartFile(
                "file", "doc.pdf", "application/pdf", "ok".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> storageService.store(traversalName))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("inválido");

        assertThatThrownBy(() -> storageService.store(normalFile, "../escapar"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("inválida");
    }

    @Test
    @DisplayName("store envuelve IOException en RuntimeException cuando falla lectura del stream")
    void store_falloLecturaStream_lanzaRuntimeException() throws IOException {
        MultipartFile brokenFile = mock(MultipartFile.class);
        when(brokenFile.isEmpty()).thenReturn(false);
        when(brokenFile.getOriginalFilename()).thenReturn("broken.pdf");
        when(brokenFile.getInputStream()).thenThrow(new IOException("Error de E/S simulado"));

        assertThatThrownBy(() -> storageService.store(brokenFile))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Fallo al almacenar");
    }

    @Test
    @DisplayName("loadAsResource carga archivo en subruta y soporta fallback plano en raíz")
    void loadAsResource_rutaDirectaYFallbackPlano_retornaResourceLegible() throws IOException {
        MockMultipartFile nestedFile = new MockMultipartFile(
                "file", "dam.pdf", "application/pdf", "contenido-dam".getBytes(StandardCharsets.UTF_8));
        String storedNested = storageService.store(nestedFile, "expedientes/exp-1");

        Resource loadedDirect = storageService.loadAsResource(storedNested);
        assertThat(loadedDirect.exists()).isTrue();
        assertThat(loadedDirect.isReadable()).isTrue();

        // Crear archivo directamente en raíz para verificar fallback cuando se consulta con subruta
        Path flatFile = tempDir.resolve("legacy-doc.txt");
        Files.writeString(flatFile, "legacy");
        Resource loadedFallback = storageService.loadAsResource("antigua/carpeta/legacy-doc.txt");
        assertThat(loadedFallback.exists()).isTrue();
        assertThat(loadedFallback.getFilename()).isEqualTo("legacy-doc.txt");
    }

    @Test
    @DisplayName("loadAsResource valida nulo, vacío, path traversal y archivo inexistente")
    void loadAsResource_entradasInvalidasOInexistentes_lanzaExcepcion() {
        assertThatThrownBy(() -> storageService.loadAsResource(null))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> storageService.loadAsResource("   "))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> storageService.loadAsResource("../../secret.txt"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storageService.loadAsResource("no-existe/archivo.pdf"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("delete elimina archivo en subruta, soporta fallback plano e ignora traversal y nulos")
    void delete_casosNormalesYLimites_operaSinErrores() throws IOException {
        MockMultipartFile file = new MockMultipartFile(
                "file", "borrar.pdf", "application/pdf", "bye".getBytes(StandardCharsets.UTF_8));
        String stored = storageService.store(file, "temp");
        assertThat(Files.exists(tempDir.resolve(stored))).isTrue();

        storageService.delete(stored);
        assertThat(Files.exists(tempDir.resolve(stored))).isFalse();

        // Fallback plano
        Path flat = tempDir.resolve("flat-delete.txt");
        Files.writeString(flat, "delete-me");
        storageService.delete("sub/inexistente/flat-delete.txt");
        assertThat(Files.exists(flat)).isFalse();

        // Casos seguros que no deben lanzar ni borrar fuera
        Path safeFile = Files.writeString(tempDir.resolve("keep.txt"), "keep");
        storageService.delete(null);
        storageService.delete("   ");
        storageService.delete("../keep.txt");
        storageService.delete("inexistente.pdf");
        assertThat(Files.exists(safeFile)).isTrue();
    }
}
