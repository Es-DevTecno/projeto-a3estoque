// Testa o Configurar.java numa pasta de mentirinha, com chaves falsas (sem Firebase e sem precisar do Docker).
//
//     java testes/TesteConfigurar.java        (na raiz do projeto)

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class TesteConfigurar {

    static final Path RAIZ = Path.of("").toAbsolutePath();
    static final String API = "AIzaSyA1234567890abcdefghijklmnopqrstuv";
    static int total = 0;
    static final List<String> falhas = new ArrayList<>();

    record Saida(int codigo, String texto) {}

    static void verificar(String descricao, boolean ok) { verificar(descricao, ok, ""); }

    static void verificar(String descricao, boolean ok, String detalhe) {
        total++;
        System.out.println((ok ? "  ok   " : "  FALHA ") + descricao + (ok ? "" : "  " + detalhe));
        if (!ok) falhas.add(descricao);
    }

    static void chaveFalsa(Path pasta, String projectId, String arquivo) throws IOException {
        Files.writeString(pasta.resolve(arquivo), "{\"type\": \"service_account\", \"project_id\": \"" + projectId
                + "\", \"private_key_id\": \"x\", \"private_key\": \"-----BEGIN PRIVATE KEY-----\\nSEGREDO-FALSO\\n-----END PRIVATE KEY-----\\n\"}");
    }

    static Saida rodar(Path proj, Path casa, String... argumentos) throws Exception {
        List<String> comando = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Duser.home=" + casa, proj.resolve("Configurar.java").toString()));
        comando.addAll(List.of(argumentos));
        Process p = new ProcessBuilder(comando).directory(proj.toFile()).redirectErrorStream(true)
                .redirectInput(ProcessBuilder.Redirect.from(Path.of(System.getProperty("os.name").startsWith("Windows") ? "NUL" : "/dev/null").toFile()))
                .start();
        String texto = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!p.waitFor(120, TimeUnit.SECONDS)) { p.destroyForcibly(); throw new IllegalStateException("travou"); }
        return new Saida(p.exitValue(), texto);
    }

    static Map<String, String> lerEnv(Path proj) throws IOException {
        Map<String, String> m = new HashMap<>();
        for (String l : Files.readAllLines(proj.resolve(".env"))) {
            int i = l.indexOf('=');
            if (i > 0 && !l.startsWith("#")) m.put(l.substring(0, i), l.substring(i + 1));
        }
        return m;
    }

    static List<String> nomes(Path pasta) throws IOException {
        try (Stream<Path> s = Files.list(pasta)) { return s.map(p -> p.getFileName().toString()).sorted().toList(); }
    }

    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory("a3-configurar-");
        try {
            Path proj = Files.createDirectories(base.resolve("proj"));
            Path dl = Files.createDirectories(base.resolve("casa/Downloads"));
            Path casa = base.resolve("casa");
            Files.copy(RAIZ.resolve("Configurar.java"), proj.resolve("Configurar.java"));
            Files.copy(RAIZ.resolve(".env.exemplo"), proj.resolve(".env.exemplo"));

            System.out.println("1. Falta chave");
            chaveFalsa(dl, "a3-auth-1a2b3", "a3-auth-1a2b3-firebase-adminsdk-aaaaa-1.json");
            Saida r = rodar(proj, casa, "--api-key", API, "--email", "eu@exemplo.com", "--sem-subir");
            verificar("sem as 3 chaves ele para e diz qual falta", r.codigo() == 1 && r.texto().contains("estoque") && r.texto().contains("pedido"), r.texto());
            verificar("e não cria o .env", !Files.exists(proj.resolve(".env")));

            System.out.println("2. Tudo certo");
            chaveFalsa(dl, "a3-estoque-9z", "a3-estoque-9z-firebase-adminsdk-bbbbb-2.json");
            chaveFalsa(dl, "a3-pedidos-7q", "a3-pedidos-7q-firebase-adminsdk-ccccc-3.json");
            chaveFalsa(dl, "outro-projeto", "outro-projeto-firebase-adminsdk-ddddd-4.json");
            Files.writeString(dl.resolve("package.json"), "{\"x\": 1}");
            r = rodar(proj, casa, "--api-key", API, "--email", "eu@exemplo.com", "--sem-subir");
            // termina em 1 só se o Docker não estiver aberto; nos dois casos o .env já foi criado
            verificar("cria o .env", Files.exists(proj.resolve(".env")), r.texto());
            Map<String, String> env = lerEnv(proj);
            verificar("os ids reais dos projetos vêm de dentro das chaves",
                    "a3-auth-1a2b3".equals(env.get("AUTH_PROJECT_ID")) && "a3-estoque-9z".equals(env.get("ESTOQUE_PROJECT_ID"))
                            && "a3-pedidos-7q".equals(env.get("PEDIDOS_PROJECT_ID")), env.toString());
            verificar("TOKEN_INTERNO tem 64 caracteres hexadecimais", Pattern.matches("[0-9a-f]{64}", env.getOrDefault("TOKEN_INTERNO", "")));
            verificar("ADMIN_EMAILS e a chave Web ficam no .env", "eu@exemplo.com".equals(env.get("ADMIN_EMAILS")) && API.equals(env.get("FIREBASE_API_KEY")));
            verificar("o CORS do exemplo é mantido", env.getOrDefault("CORS_ORIGENS", "").contains("5500"));
            verificar("as 3 chaves vão para chaves/ com o nome certo",
                    nomes(proj.resolve("chaves")).equals(List.of("a3-auth-key.json", "a3-estoque-key.json", "a3-pedidos-key.json")));
            if (System.getProperty("os.name").toLowerCase().contains("linux")) {
                verificar("no Linux a chave fica legível para o container (usuário 1001 do Docker)",
                        Files.getPosixFilePermissions(proj.resolve("chaves/a3-auth-key.json")).contains(java.nio.file.attribute.PosixFilePermission.OTHERS_READ));
            }
            verificar("as chaves saem da pasta Downloads (não sobra cópia solta)",
                    nomes(dl).stream().noneMatch(n -> n.startsWith("a3-") && n.contains("firebase-adminsdk")));
            verificar("chave de outro projeto e JSON qualquer ficam quietos no lugar",
                    Files.exists(dl.resolve("outro-projeto-firebase-adminsdk-ddddd-4.json")) && Files.exists(dl.resolve("package.json")));
            verificar("avisa da chave que não é de nenhum dos 3", r.texto().contains("outro-projeto"));
            verificar("não imprime segredo nenhum", !r.texto().contains("SEGREDO-FALSO") && !r.texto().contains(env.get("TOKEN_INTERNO")));

            System.out.println("3. Rodar de novo");
            r = rodar(proj, casa, "--api-key", API, "--email", "eu@exemplo.com", "--sem-subir");
            verificar("mantém o mesmo TOKEN_INTERNO", env.get("TOKEN_INTERNO").equals(lerEnv(proj).get("TOKEN_INTERNO")));
            verificar("acha as chaves que já estão em chaves/", !r.texto().contains("FALTA"), r.texto());

            System.out.println("4. Sem terminal e sem opções");
            Files.delete(proj.resolve(".env"));
            r = rodar(proj, casa, "--sem-subir");
            verificar("pede para informar em vez de travar", r.codigo() != 0 && r.texto().contains("Falta informar"), r.texto());
        } finally {
            try (Stream<Path> s = Files.walk(base)) { s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        }

        System.out.println();
        if (!falhas.isEmpty()) {
            System.out.println(falhas.size() + " de " + total + " verificações falharam:");
            falhas.forEach(f -> System.out.println("  - " + f));
            System.exit(1);
        }
        System.out.println("Tudo certo: " + total + " verificações do Configurar.java passaram.");
    }
}
