# Payment Service

Microsserviço de pagamentos, par do `order-service`. Projeto de estudos.

Java 25 · Spring Boot 4.1 · MySQL 8.4 · Flyway · porta **8082** · database `payment_db`

## Status

Esqueleto, domínio e API de leitura prontos. Ainda **não** consome eventos nem cobra.

```
PENDING ──► PROCESSING ──► APPROVED ──► REFUND_PENDING ──► REFUNDED
   │          │   └──────► DECLINED
   └──────────┴──────────► CANCELLED
```

Só uma recusa explícita do gateway leva a `DECLINED`. Falha de comunicação mantém o status e agenda nova tentativa.

## Como executar

```bash
./mvnw verify            # testes (precisa do Docker)

cp .env.example .env     # preencha DB_USERNAME e DB_PASSWORD
./mvnw spring-boot:run   # precisa do database payment_db no MySQL
```

| Método | Rota | Descrição |
|---|---|---|
| GET | `/api/v1/payments/{id}` | Busca pelo id |
| GET | `/api/v1/payments?orderId=` | Busca o pagamento de um pedido |

## Kubernetes

Mesmo modelo do `order-service`: os dois rodam no namespace `apps` e usam o mesmo Gateway (`../infra/k8s/apps`, NodePort **32001**), com *least request* entre os pods. Daqui só `/api/v1/payments` é exposto. O MySQL é o compartilhado de `../infra/k8s`, que roda no namespace `infra`; o app o acessa por `mysql.infra.svc.cluster.local`.

Pré-requisito: Envoy Gateway, a GatewayClass e a infra já aplicados (ver README do `order-service`).

```bash
# 1. imagem: o minikube usa containerd e não enxerga o Docker local, então carregue a imagem nele
#    (sem isso o pod fica em ImagePullBackOff tentando baixar do Docker Hub)
docker build -t payment-service:0.0.1-SNAPSHOT .
minikube image load payment-service:0.0.1-SNAPSHOT

# 2. database payment_db (uma vez só; o MySQL do cluster só cria o order_db).
#    Troque <usuario> pelo DB_USERNAME do k8s/secret.env.
kubectl -n infra exec -it mysql-0 -- sh -c \
  'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "CREATE DATABASE IF NOT EXISTS payment_db; GRANT ALL ON payment_db.* TO \`<usuario>\`@\`%\`;"'

# 3. aplicação
cp k8s/secret.env.example k8s/secret.env   # preencha DB_USERNAME e DB_PASSWORD
kubectl apply -k k8s
kubectl apply -f k8s/swagger-route.yaml    # opcional: Swagger pelo Gateway

# no minikube, em outro terminal, para o Gateway receber um IP
minikube tunnel
kubectl -n apps get gateway apps   # coluna ADDRESS
```

O `ServiceMonitor` e o dashboard do Grafana (`k8s/grafana-dashboard.yaml`) seguem os do order-service, filtrando por `namespace="apps"` e `job="payment-service"`.
