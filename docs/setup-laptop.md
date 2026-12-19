# Installation du poste — Debian 12, 12 Go de RAM

## 1. Gagner de la mémoire : zram
Swap compressé en RAM, très efficace avec plusieurs JVM.
```bash
sudo apt install -y zram-tools
echo -e "ALGO=zstd\nPERCENT=50" | sudo tee /etc/default/zramswap
sudo systemctl restart zramswap
swapon --show   # doit afficher /dev/zram0
```

## 2. Outils de base
```bash
sudo apt install -y git curl unzip zip jq make
```

## 3. Docker Engine + plugin Compose
Suivre la doc officielle « Install Docker Engine on Debian » (dépôt APT de Docker), puis :
```bash
sudo usermod -aG docker $USER   # puis se reconnecter
docker compose version
```

## 4. Java 25 + Maven (via SDKMAN)
```bash
curl -s "https://get.sdkman.io" | bash
source "$HOME/.sdkman/bin/sdkman-init.sh"
sdk install java 25-tem        # vérifier l'identifiant exact avec : sdk list java
java -version
```
Maven : utiliser le wrapper `./mvnw` du projet.

## 5. Node 24 LTS + Angular CLI
```bash
curl -fsSL https://fnm.vercel.app/install | bash   # gestionnaire de versions Node
fnm install 24 && fnm default 24
npm install -g @angular/cli@22
```

## 6. GitHub CLI
Suivre « Installing gh on Linux » (dépôt APT officiel), puis :
```bash
gh auth login
```

## 7. Claude Code
Installation depuis la documentation officielle de Claude Code (installeur natif ou npm), puis dans le repo :
```bash
cd ebank && claude
> /implement-spec SPEC-001
```

## 8. K3s (semaine 8 seulement)
```bash
curl -sfL https://get.k3s.io | sh -s - --write-kubeconfig-mode 644
mkdir -p ~/.kube && cp /etc/rancher/k3s/k3s.yaml ~/.kube/config
kubectl get nodes
```
Points d'attention :
- **K3s utilise containerd, pas Docker** : les images construites avec Docker n'y sont pas visibles.
  Soit `docker save ebank-backend:dev | sudo k3s ctr images import -`, soit un registre local (`registry:2`) déclaré dans `/etc/rancher/k3s/registries.yaml`.
- Traefik (ingress) et local-path (stockage) sont inclus : garde-les.
- Installer **k9s** et **helm**.
- Pour économiser la RAM : `sudo systemctl stop k3s` quand tu développes en mode Compose.

## 9. Deux modes de travail
| Mode | Ce qui tourne | RAM approx. |
|---|---|---|
| **Dev** | IntelliJ + navigateur + `compose --profile core` + backend + `ng serve` | ~8–9 Go |
| **Démo K3s** | K3s + ArgoCD + stack déployée, **IDE fermé** | ~6–7 Go |

Ne lance jamais les deux en même temps.

## 10. Vérification
```bash
docker compose --profile core up -d
docker compose ps                      # tout en "healthy"
open http://localhost:8180             # Keycloak (admin/admin)
open http://localhost:8025             # Mailpit
```
