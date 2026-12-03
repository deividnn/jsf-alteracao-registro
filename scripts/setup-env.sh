#!/usr/bin/env bash
# Script idempotente de instalaÃ§Ã£o e verificaÃ§Ã£o de prÃ©-requisitos no Linux (JDK 25 LTS e Kiri).
# Suporta a flag --skip-install para apenas revalidar o ambiente sem instalar pacotes.

# Aborta imediatamente em caso de erro, variÃ¡vel nÃ£o definida ou falha em pipeline.
set -euo pipefail

# Controla se o script deve pular instalaÃ§Ãµes e apenas validar o ambiente.
SKIP_INSTALL=false

# Processa argumentos de linha de comando.
for arg in "$@"; do
    case "$arg" in
        --skip-install)
            SKIP_INSTALL=true
            ;;
        *)
            echo "[ERRO] Argumento desconhecido: $arg" >&2
            echo "Uso: $0 [--skip-install]" >&2
            exit 1
            ;;
    esac
done

# Detecta a arquitetura da mÃ¡quina (x86_64 ou arm64) para seleÃ§Ã£o dos binÃ¡rios corretos.
detect_arch() {
    local raw_arch
    raw_arch="$(uname -m)"
    case "$raw_arch" in
        x86_64|amd64)
            echo "x86_64"
            ;;
        aarch64|arm64)
            echo "arm64"
            ;;
        *)
            echo "[ERRO] Arquitetura nÃ£o suportada: $raw_arch" >&2
            exit 1
            ;;
    esac
}

# Detecta o gerenciador de pacotes nativo da distribuiÃ§Ã£o Linux.
detect_pkg_manager() {
    if command -v apt-get >/dev/null 2>&1; then
        echo "apt"
    elif command -v dnf >/dev/null 2>&1; then
        echo "dnf"
    elif command -v yum >/dev/null 2>&1; then
        echo "yum"
    elif command -v zypper >/dev/null 2>&1; then
        echo "zypper"
    else
        echo "unknown"
    fi
}

# Retorna a versÃ£o principal do Java instalado ou 0 se nÃ£o encontrado.
get_java_major() {
    if ! command -v java >/dev/null 2>&1; then
        echo "0"
        return
    fi
    local version_line
    version_line="$(java -version 2>&1 | head -n 1)"
    echo "$version_line" | sed -E 's/.*"([0-9]+).*/\1/' || echo "0"
}

# Instala o Eclipse Temurin JDK 25 via API oficial da Adoptium em /opt/temurin-25 como fallback universal.
install_temurin_25_tarball() {
    local arch="$1"
    local adoptium_arch="x64"
    if [ "$arch" = "arm64" ]; then
        adoptium_arch="aarch64"
    fi

    local url="https://api.adoptium.net/v3/binary/latest/25/ga/linux/${adoptium_arch}/jdk/hotspot/normal/eclipse"
    local tmp_tar="/tmp/temurin-25-${adoptium_arch}.tar.gz"

    echo "[INFO] Baixando Eclipse Temurin JDK 25 (fallback Adoptium) de ${url}..."
    curl -fSL "$url" -o "$tmp_tar"

    # Extrai o tarball para /opt/temurin-25 removendo o diretÃ³rio raiz interno.
    sudo rm -rf /opt/temurin-25
    sudo mkdir -p /opt/temurin-25
    sudo tar -xzf "$tmp_tar" -C /opt/temurin-25 --strip-components=1
    rm -f "$tmp_tar"

    # Registra JAVA_HOME e PATH para todos os usuÃ¡rios em /etc/profile.d/temurin-25.sh.
    sudo tee /etc/profile.d/temurin-25.sh >/dev/null <<'EOF'
export JAVA_HOME=/opt/temurin-25
export PATH="$JAVA_HOME/bin:$PATH"
EOF
    sudo chmod +x /etc/profile.d/temurin-25.sh
    export JAVA_HOME=/opt/temurin-25
    export PATH="$JAVA_HOME/bin:$PATH"
    echo "[OK] Eclipse Temurin JDK 25 instalado em /opt/temurin-25."
}

# Garante que o JDK 25 esteja disponÃ­vel, tentando o repositÃ³rio nativo antes do fallback Adoptium.
ensure_jdk25() {
    local arch="$1"
    local pkg_mgr="$2"
    local major
    major="$(get_java_major)"

    if [ "$major" -ge 25 ] 2>/dev/null; then
        echo "[OK] JDK ${major} jÃ¡ estÃ¡ instalado."
        return
    fi

    if [ "$SKIP_INSTALL" = true ]; then
        echo "[ERRO] JDK 25 nÃ£o encontrado (modo --skip-install ativo)." >&2
        exit 1
    fi

    echo "[INFO] Tentando instalar OpenJDK 25 pelo gerenciador nativo (${pkg_mgr})..."
    local installed=false
    case "$pkg_mgr" in
        apt)
            if sudo apt-get update -qq && sudo apt-get install -y openjdk-25-jdk >/dev/null 2>&1; then
                installed=true
            fi
            ;;
        dnf)
            if sudo dnf install -y java-25-openjdk-devel >/dev/null 2>&1; then
                installed=true
            fi
            ;;
        yum)
            if sudo yum install -y java-25-openjdk-devel >/dev/null 2>&1; then
                installed=true
            fi
            ;;
        zypper)
            if sudo zypper --non-interactive install java-25-openjdk-devel >/dev/null 2>&1; then
                installed=true
            fi
            ;;
    esac

    # Caso a distribuiÃ§Ã£o nÃ£o ofereÃ§a o pacote nativo do OpenJDK 25, aplica fallback Adoptium.
    if [ "$installed" = false ]; then
        echo "[INFO] Pacote nativo OpenJDK 25 indisponÃ­vel na distro; aplicando fallback Temurin 25..."
        install_temurin_25_tarball "$arch"
    fi
}

# Garante a instalaÃ§Ã£o do Kiri consultando https://runkiri.com/downloads.js para .deb ou .rpm.
ensure_kiri() {
    local arch="$1"
    local pkg_mgr="$2"

    if command -v kiri >/dev/null 2>&1 || command -v docker >/dev/null 2>&1; then
        echo "[OK] CLI do Kiri/Docker jÃ¡ estÃ¡ disponÃ­vel."
        return
    fi

    if [ "$SKIP_INSTALL" = true ]; then
        echo "[ERRO] Kiri nÃ£o encontrado (modo --skip-install ativo)." >&2
        exit 1
    fi

    local pkg_prefix="linux-deb"
    local pkg_ext="deb"
    if [ "$pkg_mgr" = "dnf" ] || [ "$pkg_mgr" = "yum" ] || [ "$pkg_mgr" = "zypper" ]; then
        pkg_prefix="linux-rpm"
        pkg_ext="rpm"
    fi

    echo "[INFO] Consultando manifesto oficial do Kiri (${pkg_prefix}-${arch})..."
    local manifest
    manifest="$(curl -fsSL https://runkiri.com/downloads.js)"
    local download_url
    download_url="$(echo "$manifest" | grep -oE "https://[^\"']+${pkg_prefix}[^\"']*${arch}[^\"']*\.${pkg_ext}" | head -n 1 || true)"

    if [ -z "$download_url" ]; then
        echo "[ERRO] NÃ£o foi possÃ­vel localizar o pacote Kiri (${pkg_prefix}/${arch}) em https://runkiri.com/downloads.js." >&2
        exit 1
    fi

    local tmp_pkg="/tmp/kiri-setup.${pkg_ext}"
    echo "[INFO] Baixando Kiri de ${download_url}..."
    curl -fSL "$download_url" -o "$tmp_pkg"

    # Instala o pacote baixado de acordo com o formato (.deb ou .rpm).
    if [ "$pkg_ext" = "deb" ]; then
        sudo apt-get install -y "$tmp_pkg"
    elif [ "$pkg_mgr" = "dnf" ]; then
        sudo dnf install -y "$tmp_pkg"
    elif [ "$pkg_mgr" = "yum" ]; then
        sudo yum localinstall -y "$tmp_pkg"
    elif [ "$pkg_mgr" = "zypper" ]; then
        sudo zypper --non-interactive install --allow-unsigned-rpm "$tmp_pkg"
    fi
    rm -f "$tmp_pkg"
    echo "[OK] Kiri instalado com sucesso."
}

# Ponto de entrada principal do script.
echo "=== VerificaÃ§Ã£o de Ambiente (Linux) ==="
ARCH="$(detect_arch)"
PKG_MGR="$(detect_pkg_manager)"
echo "[INFO] Arquitetura: ${ARCH} | Gerenciador: ${PKG_MGR}"

ensure_jdk25 "$ARCH" "$PKG_MGR"
ensure_kiri "$ARCH" "$PKG_MGR"

# Exibe resumo final do ambiente validado.
echo ""
java -version
echo "[OK] Ambiente Linux pronto para compilar e executar o projeto com Kiri."
