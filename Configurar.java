// Deixa o projeto pronto para rodar com Docker, em um comando (precisa só do JDK 21, o mesmo do IntelliJ):
//
//     java Configurar.java          (na raiz do projeto, sem compilar nada)
//
// O que ele faz, depois que você baixou as 3 chaves do Firebase:
//   1. procura as chaves (.json) em ./chaves, ~/chaves-a3 e ~/Downloads e descobre qual é de qual projeto
//      lendo o "project_id" de dentro do arquivo (assim o id real do projeto nunca fica errado no .env);
//   2. move cada uma para ./chaves com o nome certo (a3-auth-key.json, a3-estoque-key.json, a3-pedidos-key.json);
//   3. gera o TOKEN_INTERNO e cria o arquivo .env (pergunta só a chave Web do Firebase e o seu e-mail de ADMIN);
//   4. confere o Docker e, se você quiser, sobe tudo: docker compose up --build.
//
// Opções: --chaves-de PASTA (se as chaves estiverem em outro lugar)  --api-key CHAVE  --email EMAIL  --subir  --sem-subir
// Nada daqui vai para o GitHub (.env e chaves/ estão no .gitignore) e nenhum segredo é impresso na tela.

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class Configurar {

    // palavra que aparece no id do projeto -> {arquivo em ./chaves, variável do .env}
    static final Map<String, String[]> PROJETOS = new LinkedHashMap<>();
    static {
        PROJETOS.put("auth", new String[]{"a3-auth-key.json", "AUTH_PROJECT_ID"});
        PROJETOS.put("estoque", new String[]{"a3-estoque-key.json", "ESTOQUE_PROJECT_ID"});
        PROJETOS.put("pedido", new String[]{"a3-pedidos-key.json", "PEDIDOS_PROJECT_ID"});
    }
    static final long LIMITE_TAMANHO_CHAVE = 20_000; // uma chave de serviço tem uns 2 KB; ignora JSON grande

    static final Path RAIZ = Path.of("").toAbsolutePath();
    static final Path PASTA_CHAVES = RAIZ.resolve("chaves");
    static final boolean NO_LINUX = System.getProperty("os.name", "").toLowerCase().contains("linux");
    static final Path ARQUIVO_ENV = RAIZ.resolve(".env");
    static final Path MODELO_ENV = RAIZ.resolve(".env.exemplo");
    static final BufferedReader TECLADO = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));

    record Chave(Path caminho, String projectId) {}

    public static void main(String[] argumentos) throws Exception {
        List<String> extras = new ArrayList<>();
        String apiKey = null, email = null;
        boolean subir = false, semSubir = false;
        for (int i = 0; i < argumentos.length; i++) {
            switch (argumentos[i]) {
                case "--chaves-de" -> extras.add(valorDe(argumentos, ++i));
                case "--api-key" -> apiKey = valorDe(argumentos, ++i);
                case "--email" -> email = valorDe(argumentos, ++i);
                case "--subir" -> subir = true;
                case "--sem-subir" -> semSubir = true;
                default -> sair("Opção desconhecida: " + argumentos[i] + ". Veja o começo do arquivo Configurar.java.");
            }
        }
        if (!Files.exists(MODELO_ENV)) sair("Rode na raiz do projeto (onde fica o arquivo .env.exemplo).");

        System.out.println("== 1. Chaves do Firebase ==");
        List<String> avisos = new ArrayList<>();
        Map<String, Chave> escolhidas = acharChaves(extras, avisos);
        avisos.forEach(a -> System.out.println("  aviso: " + a));
        List<String> faltando = PROJETOS.keySet().stream().filter(n -> !escolhidas.containsKey(n)).toList();
        if (!faltando.isEmpty()) {
            for (String n : faltando) {
                System.out.println("  FALTA a chave do projeto de " + n + " (o id do projeto precisa ter \"" + n + "\" no nome).");
            }
            System.out.println("\nBaixe em cada projeto: Configurações do projeto > Contas de serviço > Gerar nova chave privada.");
            System.out.println("Pode deixar na pasta Downloads. Depois rode este comando de novo.");
            System.exit(1);
        }
        escolhidas.forEach((nome, c) -> System.out.printf("  ok  %-8s -> projeto %s%n", nome, c.projectId()));
        instalarChaves(escolhidas);
        System.out.println("  chaves guardadas em chaves/ (essa pasta não vai para o GitHub)");

        System.out.println("\n== 2. Arquivo .env ==");
        Map<String, String> atual = lerEnv();
        if (apiKey == null) {
            apiKey = perguntar("Chave de API da Web (console.cloud.google.com/apis/credentials, projeto a3-auth > Browser key > Exibir chave)",
                    atual.getOrDefault("FIREBASE_API_KEY", ""));
        }
        if (!apiKey.matches("AIza[0-9A-Za-z_\\-]{35}")) {
            System.out.println("  aviso: essa chave não parece uma chave Web do Firebase (costuma começar com \"AIza\" e ter 39 caracteres).");
        }
        if (email == null) {
            email = perguntar("Seu e-mail, que vira ADMIN ao criar a conta",
                    atual.getOrDefault("ADMIN_EMAILS", "").replace("seu-email@exemplo.com", ""));
        }
        if (!email.contains("@")) sair("Esse e-mail não parece certo.");
        String token = atual.getOrDefault("TOKEN_INTERNO", "");
        if (token.length() < 32 || token.startsWith("troque-isto")) token = gerarToken();

        Map<String, String> valores = new LinkedHashMap<>();
        valores.put("TOKEN_INTERNO", token);
        valores.put("FIREBASE_API_KEY", apiKey);
        valores.put("ADMIN_EMAILS", email);
        PROJETOS.forEach((nome, dados) -> valores.put(dados[1], escolhidas.get(nome).projectId()));
        escreverEnv(valores);
        System.out.println("  .env criado (TOKEN_INTERNO gerado, ids dos projetos lidos das chaves).");

        System.out.println("\n== 3. Docker ==");
        String problema = problemaDoDocker();
        if (problema != null) {
            System.out.println("  " + problema);
            System.out.println("\nQuando o Docker estiver aberto, suba com:  docker compose up --build");
            System.exit(1);
        }
        System.out.println("  ok  Docker funcionando.");

        System.out.println("\nTudo pronto. Depois que subir:");
        System.out.println("  1. Abra http://localhost:5500 > Criar conta, com o e-mail de ADMIN que você informou.");
        System.out.println("  2. Menu Estoque > Cadastrar produtos de exemplo (ou + Novo produto).");
        if (!subir && !semSubir) subir = perguntar("\nSubir agora com Docker? (s/n)", "s").toLowerCase().startsWith("s");
        if (subir) {
            System.out.println("\nSubindo (a primeira vez demora alguns minutos; Ctrl+C para parar)...\n");
            System.exit(new ProcessBuilder("docker", "compose", "up", "--build").directory(RAIZ.toFile()).inheritIO().start().waitFor());
        }
        System.out.println("\nPara subir quando quiser:  docker compose up --build");
    }

    // ---------- chaves ----------

    static Map<String, Chave> acharChaves(List<String> extras, List<String> avisos) throws IOException {
        Path casa = Path.of(System.getProperty("user.home"));
        List<Path> pastas = new ArrayList<>();
        extras.forEach(p -> pastas.add(Path.of(p)));
        // só nomes sem acento: o Java quebra com acento em caminho quando o sistema está em outro idioma/locale
        pastas.addAll(List.of(PASTA_CHAVES, casa.resolve("chaves-a3"), casa.resolve("Downloads")));

        Set<Path> candidatos = new LinkedHashSet<>();
        for (Path pasta : pastas) {
            if (!Files.isDirectory(pasta)) continue;
            try (Stream<Path> arquivos = Files.list(pasta)) {
                arquivos.filter(a -> Files.isRegularFile(a) && a.getFileName().toString().toLowerCase().endsWith(".json"))
                        .forEach(a -> candidatos.add(a.toAbsolutePath().normalize()));
            }
        }
        List<Path> maisNovasPrimeiro = new ArrayList<>(candidatos);
        maisNovasPrimeiro.sort(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed());

        Map<String, Chave> escolhidas = new LinkedHashMap<>();
        for (Path caminho : maisNovasPrimeiro) {
            String projectId = lerProjectId(caminho);
            if (projectId == null) continue;
            String nome = qualProjeto(projectId);
            if (nome == null) {
                avisos.add("A chave \"" + caminho.getFileName() + "\" é do projeto \"" + projectId
                        + "\", que não tem auth, estoque ou pedido no nome. Ignorei.");
            } else if (!escolhidas.containsKey(nome)) {
                escolhidas.put(nome, new Chave(caminho, projectId));
            } else if (!escolhidas.get(nome).projectId().equals(projectId)) {
                avisos.add("Achei mais de uma chave para \"" + nome + "\" (" + escolhidas.get(nome).projectId()
                        + " e " + projectId + "). Usei a mais nova.");
            }
        }
        // mesma ordem de sempre (auth, estoque, pedido), para a saída ficar previsível
        Map<String, Chave> ordenadas = new LinkedHashMap<>();
        PROJETOS.keySet().forEach(n -> { if (escolhidas.containsKey(n)) ordenadas.put(n, escolhidas.get(n)); });
        return ordenadas;
    }

    /** Devolve o project_id se o arquivo for mesmo uma chave de serviço do Firebase; senão, null. */
    static String lerProjectId(Path caminho) {
        try {
            if (Files.size(caminho) > LIMITE_TAMANHO_CHAVE) return null;
            String json = Files.readString(caminho, StandardCharsets.UTF_8);
            boolean servico = Pattern.compile("\"type\"\\s*:\\s*\"service_account\"").matcher(json).find();
            boolean temChavePrivada = Pattern.compile("\"private_key\"\\s*:").matcher(json).find();
            Matcher id = Pattern.compile("\"project_id\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
            return servico && temChavePrivada && id.find() ? id.group(1) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static String qualProjeto(String projectId) {
        List<String> achados = PROJETOS.keySet().stream().filter(n -> projectId.toLowerCase().contains(n)).toList();
        return achados.size() == 1 ? achados.get(0) : null;
    }

    static void instalarChaves(Map<String, Chave> escolhidas) throws IOException {
        Files.createDirectories(PASTA_CHAVES);
        for (Map.Entry<String, Chave> e : escolhidas.entrySet()) {
            Path destino = PASTA_CHAVES.resolve(PROJETOS.get(e.getKey())[0]).toAbsolutePath().normalize();
            if (!e.getValue().caminho().equals(destino)) {
                Files.move(e.getValue().caminho(), destino, StandardCopyOption.REPLACE_EXISTING); // move: não sobra chave solta em Downloads
            }
            permissaoDaChave(destino);
        }
        if (NO_LINUX) permissao(PASTA_CHAVES, "rwxr-xr-x");
    }

    // No Linux o Docker usa o disco de verdade: o container roda com outro usuário (uid 1001) e não lê um arquivo
    // que só o seu usuário enxerga. Por isso a chave fica legível (644). No Mac e no Windows o Docker Desktop cuida disso.
    static void permissaoDaChave(Path arquivo) {
        permissao(arquivo, NO_LINUX ? "rw-r--r--" : "rw-------");
    }

    // ---------- .env ----------

    static Map<String, String> lerEnv() throws IOException {
        Map<String, String> valores = new HashMap<>();
        if (Files.exists(ARQUIVO_ENV)) {
            for (String linha : Files.readAllLines(ARQUIVO_ENV, StandardCharsets.UTF_8)) {
                int igual = linha.indexOf('=');
                if (igual > 0 && !linha.stripLeading().startsWith("#")) {
                    valores.put(linha.substring(0, igual).strip(), linha.substring(igual + 1).strip());
                }
            }
        }
        return valores;
    }

    /** Usa o .env.exemplo como molde (mantém os comentários) e troca só os valores. */
    static void escreverEnv(Map<String, String> valores) throws IOException {
        Map<String, String> pendentes = new LinkedHashMap<>(valores);
        List<String> saida = new ArrayList<>();
        for (String linha : Files.readAllLines(MODELO_ENV, StandardCharsets.UTF_8)) {
            int igual = linha.indexOf('=');
            if (igual > 0 && !linha.stripLeading().startsWith("#")) {
                String chave = linha.substring(0, igual).strip();
                if (pendentes.containsKey(chave)) {
                    saida.add(chave + "=" + pendentes.remove(chave));
                    continue;
                }
            }
            saida.add(linha);
        }
        pendentes.forEach((k, v) -> saida.add(k + "=" + v));
        Files.writeString(ARQUIVO_ENV, String.join("\n", saida) + "\n", StandardCharsets.UTF_8);
        apenasDono(ARQUIVO_ENV);
    }

    static String gerarToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) hex.append(String.format("%02x", b));
        return hex.toString(); // 64 caracteres
    }

    static void apenasDono(Path arquivo) {
        permissao(arquivo, "rw-------");
    }

    static void permissao(Path caminho, String posix) {
        try {
            Files.setPosixFilePermissions(caminho, PosixFilePermissions.fromString(posix));
        } catch (UnsupportedOperationException | IOException ignorado) {
            // Windows não tem permissão POSIX: segue sem
        }
    }

    // ---------- Docker e terminal ----------

    static String problemaDoDocker() {
        try {
            if (executar("docker", "compose", "version") != 0) return NO_LINUX
                    ? "O comando \"docker compose\" não funciona. Instale o plugin: sudo dnf install docker-compose-plugin (veja o README, seção Linux)."
                    : "O comando \"docker compose\" não funciona. Atualize o Docker Desktop.";
            if (executar("docker", "info") != 0) return NO_LINUX
                    ? "O Docker não respondeu. Ligue com: sudo systemctl enable --now docker. Se disser \"permission denied\": sudo usermod -aG docker $USER, saia da sessão, entre de novo e rode outra vez."
                    : "O Docker está instalado mas desligado. Abra o Docker Desktop, espere ele ficar verde e rode de novo.";
        } catch (IOException e) {
            return NO_LINUX
                    ? "O Docker não está instalado. Veja o README, seção \"No Linux (Fedora)\"."
                    : "O Docker não está instalado. Instale o Docker Desktop (https://www.docker.com/products/docker-desktop) e abra ele.";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "Não consegui falar com o Docker. Abra o Docker Desktop e rode de novo.";
        }
        return null;
    }

    static int executar(String... comando) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(comando).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        if (!p.waitFor(60, TimeUnit.SECONDS)) { p.destroyForcibly(); return -1; }
        return p.exitValue();
    }

    static String perguntar(String texto, String padrao) throws IOException {
        System.out.print(texto + (padrao.isEmpty() ? "" : " [" + padrao + "]") + ": ");
        System.out.flush();
        String linha = TECLADO.readLine();
        if (linha == null) sair("\nFalta informar: " + texto + ". Rode no terminal ou use as opções (veja o começo do arquivo Configurar.java).");
        linha = linha.strip();
        if (linha.isEmpty() && padrao.isEmpty()) return perguntar(texto, padrao);
        return linha.isEmpty() ? padrao : linha;
    }

    static String valorDe(String[] argumentos, int i) {
        if (i >= argumentos.length) sair("Faltou o valor depois de " + argumentos[i - 1] + ".");
        return argumentos[i];
    }

    static void sair(String mensagem) {
        System.err.println(mensagem);
        System.exit(1);
    }
}
