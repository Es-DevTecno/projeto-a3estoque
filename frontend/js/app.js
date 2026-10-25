const { createApp, ref, reactive, computed, onMounted } = Vue;
const api = new ApiClient();

const app = createApp({
  setup() {
    const logado = ref(api.logado);
    const usuario = ref(api.usuario || {});
    const aba = ref('entrar');
    const verSenha = ref(false);
    const carregando = ref(false);
    const form = reactive({ nome: '', email: '', senha: '' });

    const menu = ref(false);
    const pagina = ref('painel');
    const busca = ref('');
    const buscaMovimentacoes = ref('');
    const buscaUsuarios = ref('');
    const filtroEstoque = ref('todos');
    const diaSelecionado = ref('');
    const produtos = ref([]);
    const movimentacoes = ref([]);
    const notificacoes = ref([]);
    const instancia = ref('-');
    const usuarios = ref([]);
    const carregandoDados = ref(false);
    const erroDados = ref('');
    const atualizadoEm = ref(null);

    const dialogProduto = ref(false);
    const novo = reactive({ nome: '', sku: '', quantidade: 0, estoqueMinimo: 5 });
    const dialogMov = reactive({ aberto: false, produto: null, tipo: 'ENTRADA', quantidade: 1 });

    const navegacao = [
      { id: 'painel', nome: 'Painel', icone: 'space_dashboard' },
      { id: 'produtos', nome: 'Produtos', icone: 'inventory_2' },
      { id: 'movimentacoes', nome: 'Movimentações', icone: 'swap_horiz' },
      { id: 'alertas', nome: 'Alertas', icone: 'notifications_none' },
      { id: 'usuarios', nome: 'Usuários', icone: 'group', soAdmin: true },
    ];
    const titulos = { painel: 'Painel', produtos: 'Produtos', movimentacoes: 'Movimentações', alertas: 'Alertas', usuarios: 'Usuários' };
    const filtrosEstoque = [
      { label: 'Todos', value: 'todos' },
      { label: 'Estoque baixo', value: 'baixo' },
      { label: 'Disponíveis', value: 'disponiveis' },
    ];
    function chaveData(data) {
      const ano = data.getFullYear();
      const mes = String(data.getMonth() + 1).padStart(2, '0');
      const dia = String(data.getDate()).padStart(2, '0');
      return `${ano}-${mes}-${dia}`;
    }

    const colunasProdutos = [
      { name: 'nome', label: 'Produto', field: 'nome', align: 'left', sortable: true },
      { name: 'sku', label: 'SKU', field: 'sku', align: 'left', sortable: true },
      { name: 'quantidade', label: 'Quantidade', field: 'quantidade', align: 'right', sortable: true },
      { name: 'estoqueMinimo', label: 'Mínimo', field: 'estoqueMinimo', align: 'right' },
      { name: 'status', label: 'Situação', field: 'quantidade', align: 'left' },
      { name: 'acoes', label: 'Ações', field: 'id', align: 'center' },
    ];
    const colunasMov = [
      { name: 'criadoEm', label: 'Data', field: 'criadoEm', align: 'left', format: v => formatarData(v), sortable: true },
      { name: 'produto', label: 'Produto', field: 'produto', align: 'left', sortable: true },
      { name: 'sku', label: 'SKU', field: 'sku', align: 'left' },
      { name: 'tipo', label: 'Tipo', field: 'tipo', align: 'left' },
      { name: 'quantidade', label: 'Quantidade', field: 'quantidade', align: 'right' },
      { name: 'usuarioNome', label: 'Responsável', field: 'usuarioNome', align: 'left' },
    ];
    const colunasUsuarios = [
      { name: 'nome', label: 'Nome', field: 'nome', align: 'left', sortable: true },
      { name: 'email', label: 'E-mail', field: 'email', align: 'left', sortable: true },
      { name: 'criadoEm', label: 'Cadastro', field: 'criadoEm', align: 'left', format: v => formatarData(v) },
      { name: 'papel', label: 'Perfil', field: 'papel', align: 'left' },
    ];

    const ehAdmin = computed(() => usuario.value.papel === 'admin');
    const menuVisivel = computed(() => navegacao.filter(i => !i.soAdmin || ehAdmin.value));
    const primeiroNome = computed(() => (usuario.value.nome || '').split(' ')[0]);
    const iniciais = computed(() => (usuario.value.nome || '?').split(' ').map(p => p[0]).slice(0, 2).join('').toUpperCase());
    const abaixoMinimo = computed(() => produtos.value.filter(p => p.quantidade <= p.estoqueMinimo));
    const produtosFiltrados = computed(() => {
      if (filtroEstoque.value === 'baixo') return produtos.value.filter(p => p.quantidade <= p.estoqueMinimo);
      if (filtroEstoque.value === 'disponiveis') return produtos.value.filter(p => p.quantidade > p.estoqueMinimo);
      return produtos.value;
    });
    const movimentacoesFiltradas = computed(() => {
      const termo = buscaMovimentacoes.value.trim().toLocaleLowerCase('pt-BR');
      return movimentacoes.value.filter(m => {
        if (diaSelecionado.value) {
          const dataMovimento = new Date(m.criadoEm);
          if (Number.isNaN(dataMovimento.getTime()) || chaveData(dataMovimento) !== diaSelecionado.value) return false;
        }
        if (!termo) return true;
        return [m.produto, m.sku, m.usuarioNome, m.tipo].some(valor =>
          String(valor || '').toLocaleLowerCase('pt-BR').includes(termo)
        );
      });
    });
    const usuariosFiltrados = computed(() => {
      const termo = buscaUsuarios.value.trim().toLocaleLowerCase('pt-BR');
      if (!termo) return usuarios.value;
      return usuarios.value.filter(u =>
        [u.nome, u.email, u.papel].some(valor =>
          String(valor || '').toLocaleLowerCase('pt-BR').includes(termo)
        )
      );
    });
    const serieMovimentacoes = computed(() => {
      const hoje = new Date();
      const inicioHoje = new Date(hoje.getFullYear(), hoje.getMonth(), hoje.getDate());
      const dias = Array.from({ length: 7 }, (_, indice) => {
        const data = new Date(inicioHoje);
        data.setDate(inicioHoje.getDate() - (6 - indice));
        const registros = movimentacoes.value.filter((movimento) => {
          const dataMovimento = new Date(movimento.criadoEm);
          return !Number.isNaN(dataMovimento.getTime())
            && dataMovimento.getFullYear() === data.getFullYear()
            && dataMovimento.getMonth() === data.getMonth()
            && dataMovimento.getDate() === data.getDate();
        });
        return {
          chave: chaveData(data),
          dia: new Intl.DateTimeFormat('pt-BR', { weekday: 'short' }).format(data).replace('.', ''),
          entradas: registros.filter(m => m.tipo === 'ENTRADA').length,
          saidas: registros.filter(m => m.tipo === 'SAIDA').length,
        };
      });
      const maior = Math.max(1, ...dias.flatMap(dia => [dia.entradas, dia.saidas]));
      return dias.map(dia => ({
        ...dia,
        alturaEntradas: `${Math.max(4, (dia.entradas / maior) * 100)}%`,
        alturaSaidas: `${Math.max(4, (dia.saidas / maior) * 100)}%`,
      }));
    });
    const ultimaAtualizacao = computed(() => atualizadoEm.value
      ? new Intl.DateTimeFormat('pt-BR', { hour: '2-digit', minute: '2-digit' }).format(atualizadoEm.value)
      : null
    );
    const dataAtual = computed(() => new Intl.DateTimeFormat('pt-BR', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
    }).format(new Date()));
    const diaSelecionadoLabel = computed(() => diaSelecionado.value
      ? new Intl.DateTimeFormat('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' }).format(new Date(`${diaSelecionado.value}T12:00:00`))
      : ''
    );
    const kpis = computed(() => {
      return [
        { titulo: 'Produtos cadastrados', valor: produtos.value.length, icone: 'inventory_2', cor: 'k-azul', acao: 'produtos' },
        { titulo: 'Unidades em estoque', valor: produtos.value.reduce((s, p) => s + p.quantidade, 0).toLocaleString('pt-BR'), icone: 'widgets', cor: 'k-verde', acao: 'produtos' },
        { titulo: 'Abaixo do mínimo', valor: abaixoMinimo.value.length, icone: 'warning_amber', cor: 'k-laranja', acao: 'baixo' },
        { titulo: 'Movimentações hoje', valor: movimentacoes.value.filter(m => {
          const dataMovimento = new Date(m.criadoEm);
          return !Number.isNaN(dataMovimento.getTime()) && chaveData(dataMovimento) === chaveData(new Date());
        }).length, icone: 'swap_horiz', cor: 'k-roxo', acao: 'hoje' },
      ];
    });

    function avisar(mensagem, tipo = 'positive') {
      Quasar.Notify.create({ message: mensagem, type: tipo, position: 'top-right', timeout: 2500 });
    }
    function formatarData(v) {
      return v ? new Date(v).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }) : '';
    }

    async function entrar() {
      carregando.value = true;
      try {
        api.salvarSessao(await api.login(form.email, form.senha));
        usuario.value = api.usuario;
        logado.value = true;
        form.senha = '';
        carregarTudo();
      } catch (e) { avisar(e.message, 'negative'); }
      finally { carregando.value = false; }
    }

    async function registrar() {
      carregando.value = true;
      try {
        await api.registrar({ nome: form.nome, email: form.email, senha: form.senha });
        avisar('Conta criada! Agora é só entrar.');
        aba.value = 'entrar';
      } catch (e) { avisar(e.message, 'negative'); }
      finally { carregando.value = false; }
    }

    function sair() {
      api.sair();
      logado.value = false;
      usuario.value = {};
    }

    async function carregarTudo() {
      if (carregandoDados.value) return;
      carregandoDados.value = true;
      erroDados.value = '';
      try {
        const perfil = await api.meuPerfil();
        usuario.value = perfil;
        localStorage.setItem('usuario', JSON.stringify(perfil));
        const [p, m, n, listaUsuarios] = await Promise.all([
          api.listarProdutos(),
          api.listarMovimentacoes(),
          api.listarNotificacoes(),
          perfil.papel === 'admin' ? api.listarUsuarios() : Promise.resolve([]),
        ]);
        produtos.value = p; movimentacoes.value = m; notificacoes.value = n;
        instancia.value = api.ultimaInstancia || '-';
        usuarios.value = listaUsuarios;
        atualizadoEm.value = new Date();
      } catch (e) {
        erroDados.value = e.message;
        if (!api.logado) sair();
      } finally {
        carregandoDados.value = false;
      }
    }

    function irPara(id) {
      pagina.value = id;
      menu.value = false;
    }

    function ativarKpi(kpi) {
      if (kpi.acao === 'baixo') {
        filtroEstoque.value = 'baixo';
        irPara('produtos');
      } else if (kpi.acao === 'hoje') {
        diaSelecionado.value = chaveData(new Date());
        irPara('movimentacoes');
      } else {
        filtroEstoque.value = 'todos';
        irPara('produtos');
      }
    }

    function abrirDiaMovimentacoes(chave) {
      diaSelecionado.value = chave;
      irPara('movimentacoes');
    }

    function limparFiltroDia() {
      diaSelecionado.value = '';
    }

    function abrirMovimento(produto, tipo) {
      Object.assign(dialogMov, { aberto: true, produto, tipo, quantidade: 1 });
    }

    async function confirmarMovimento() {
      carregando.value = true;
      try {
        await api.movimentar(dialogMov.produto.id, dialogMov.tipo, Number(dialogMov.quantidade));
        avisar(dialogMov.tipo === 'ENTRADA' ? 'Entrada registrada' : 'Saída registrada');
        dialogMov.aberto = false;
        await carregarTudo();
        setTimeout(carregarTudo, 1500);
      } catch (e) { avisar(e.message, 'negative'); }
      finally { carregando.value = false; }
    }

    async function criarProduto() {
      carregando.value = true;
      try {
        await api.criarProduto({ ...novo, quantidade: Number(novo.quantidade || 0), estoqueMinimo: Number(novo.estoqueMinimo || 0) });
        avisar('Produto cadastrado');
        dialogProduto.value = false;
        Object.assign(novo, { nome: '', sku: '', quantidade: 0, estoqueMinimo: 5 });
        carregarTudo();
      } catch (e) { avisar(e.message, 'negative'); }
      finally { carregando.value = false; }
    }

    async function mudarPapel(u, papel) {
      try {
        await api.alterarPapel(u.id, papel);
        u.papel = papel;
        avisar(`Perfil de ${u.nome} atualizado.`);
      } catch (e) { avisar(e.message, 'negative'); }
    }

    onMounted(() => { if (logado.value) carregarTudo(); });

    return {
      logado, usuario, aba, verSenha, carregando, form, menu, pagina, busca, buscaMovimentacoes, buscaUsuarios, filtroEstoque, diaSelecionado,
      produtos, movimentacoes, notificacoes, instancia, usuarios, colunasUsuarios, menuVisivel, mudarPapel, dialogProduto, novo, dialogMov,
      navegacao, titulos, colunasProdutos, colunasMov, filtrosEstoque,
      ehAdmin, primeiroNome, iniciais, abaixoMinimo, kpis, produtosFiltrados, movimentacoesFiltradas, usuariosFiltrados,
      serieMovimentacoes, carregandoDados, erroDados, ultimaAtualizacao, dataAtual, diaSelecionadoLabel,
      formatarData, entrar, registrar, sair, carregarTudo, irPara, ativarKpi, abrirDiaMovimentacoes, limparFiltroDia, abrirMovimento, confirmarMovimento, criarProduto,
    };
  },
});

app.use(Quasar, {
  plugins: { Notify: Quasar.Notify },
  config: {
    brand: {
      primary: '#0B2545',
      secondary: '#EC6A00',
      positive: '#12805C',
      negative: '#C62828',
      warning: '#F2A900',
      dark: '#1B2430',
    },
  },
});
Quasar.Lang.set(Quasar.Lang.ptBR);
app.mount('#q-app');
