# Déploiement local intégré
Depuis la racine, avec Docker et un profil minikube local, lancer dans Bash :
```bash
minikube start --driver=docker
docker build -t smartcampus:integration .
bash ops/minikube.sh
kubectl --context=minikube -n campus-lab get pods
kubectl --context=minikube -n campus-lab port-forward svc/smartcampus 8091:80
```
Ouvrir http://127.0.0.1:8091/index.html. Trois Pods applicatifs et un Pod PostgreSQL sont attendus. Base et volume distincts de Compose. Le script crée un secret local une fois, à conserver avec le volume. Ne pas appliquer le dossier entier seul.
