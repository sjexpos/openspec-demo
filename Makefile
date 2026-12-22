RAW_BRANCH ?= $(shell git rev-parse --abbrev-ref HEAD 2>/dev/null)
BRANCH_SLUG ?= $(if $(filter main,$(RAW_BRANCH)),main,$(shell printf '%s' '$(RAW_BRANCH)' | sed 's|^[^/]*/||' | LC_ALL=C tr -cd '[:alnum:]' | tr 'A-Z' 'a-z'))
export BRANCH_SLUG

LOCALSTACK_HOST ?= localhost
LOCALSTACK_PORT ?= 4566
POSTGRES_HOST ?= localhost
POSTGRES_PORT ?= 5432
SERVER_PORT ?= 8080
FEATURE ?= $(BRANCH_SLUG)
DBNAME ?= demo_$(FEATURE)
TESTDBNAME ?= tests_$(FEATURE)
E2E_COMPOSE_FILE ?= src/e2e/docker-compose.yml

help:
	@printf "\n"
	@printf "Usage: make [option]\n"
	@printf "\n"
	@printf "Options:\n"
	@printf "\n"
	@awk 'BEGIN {FS = ":.*?#HELP# "} /^[a-zA-Z0-9_-]+:.*?#HELP# / {printf "    \033[35m%-35s\033[0m %s\n", $$1, $$2}' $(MAKEFILE_LIST)
	@printf "\n"
	@printf "  JVM:\n"
	@awk 'BEGIN {FS = ":.*?#JVM# "} /^[a-zA-Z0-9_-]+:.*?#JVM# / {printf "    \033[35m%-35s\033[0m %s\n", $$1, $$2}' $(MAKEFILE_LIST)
	@printf "  Native:\n"
	@awk 'BEGIN {FS = ":.*?#NATIVE# "} /^[a-zA-Z0-9_-]+:.*?#NATIVE# / {printf "    \033[35m%-35s\033[0m %s\n", $$1, $$2}' $(MAKEFILE_LIST)
	@printf "\n"
	@awk 'BEGIN {FS = ":.*?#SQS# "} /^[a-zA-Z0-9_-]+:.*?#SQS# / {printf "    \033[35m%-35s\033[0m %s\n", $$1, $$2}' $(MAKEFILE_LIST)
	@awk 'BEGIN {FS = ":.*?#SSS# "} /^[a-zA-Z0-9_-]+:.*?#SSS# / {printf "    \033[35m%-35s\033[0m %s\n", $$1, $$2}' $(MAKEFILE_LIST)
	@printf "\n"

create-resources: 
	@chmod 755 ./compose/wait-for-it.sh
	@./compose/wait-for-it.sh $(POSTGRES_HOST):$(POSTGRES_PORT) -t 5 -- echo "Postgres is running"
	@PGPASSWORD=postgres psql -v ON_ERROR_STOP=0 --host $(POSTGRES_HOST) --port $(POSTGRES_PORT) --username postgres --dbname postgres -f ./compose/postgres-users.sql
	@mkdir -p target
	@sed -e "s|{{DBNAME}}|$(DBNAME)|g" ./compose/postgres-database.sql > ./target/postgres-database-develop.sql
	@PGPASSWORD=postgres psql -v ON_ERROR_STOP=1 --host $(POSTGRES_HOST) --port $(POSTGRES_PORT) --username postgres --dbname postgres -f ./target/postgres-database-develop.sql
	@mvn flyway:migrate -Dflyway.url=jdbc:postgresql://$(POSTGRES_HOST):$(POSTGRES_PORT)/$(DBNAME) -Dflyway.user=develop -Dflyway.password=develop
	@mvn flyway:info -Dflyway.url=jdbc:postgresql://$(POSTGRES_HOST):$(POSTGRES_PORT)/$(DBNAME) -Dflyway.user=develop -Dflyway.password=develop
	@sed -e "s|{{DBNAME}}|$(TESTDBNAME)|g" ./compose/postgres-database.sql > ./target/postgres-database-test.sql
	@PGPASSWORD=postgres psql -v ON_ERROR_STOP=1 --host $(POSTGRES_HOST) --port $(POSTGRES_PORT) --username postgres --dbname postgres -f ./target/postgres-database-test.sql
	@mvn flyway:migrate -Dflyway.url=jdbc:postgresql://$(POSTGRES_HOST):$(POSTGRES_PORT)/$(TESTDBNAME) -Dflyway.user=test -Dflyway.password=test
	@mvn flyway:info -Dflyway.url=jdbc:postgresql://$(POSTGRES_HOST):$(POSTGRES_PORT)/$(TESTDBNAME) -Dflyway.user=test -Dflyway.password=test
	@./compose/wait-for-it.sh $(LOCALSTACK_HOST):$(LOCALSTACK_PORT) -t 5 -- echo "Localstack is running"
	@AWS_ENDPOINT_URL=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_REGION=us-east-1 \
		aws cloudformation deploy \
		--template-file ./compose/localstack-resources.yml \
		--stack-name dev-$(FEATURE)-stack \
		--capabilities CAPABILITY_IAM CAPABILITY_NAMED_IAM \
		--parameter-overrides Environment=dev-$(FEATURE)
	@AWS_ENDPOINT_URL=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_REGION=us-east-1 \
		aws cloudformation deploy \
		--template-file ./compose/localstack-resources.yml \
		--stack-name testing-$(FEATURE)-stack \
		--capabilities CAPABILITY_IAM CAPABILITY_NAMED_IAM \
		--parameter-overrides Environment=testing-$(FEATURE)

init: create-resources #HELP# Initial goal to setup postgres and localstack resources - it is an idempotent command
	@echo "server.port:$(SERVER_PORT)" > env.properties && \
		echo "db.host:$(POSTGRES_HOST)" >> env.properties && \
		echo "db.dbname:$(DBNAME)" >> env.properties && \
		echo "aws.endpoint:http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT)" >> env.properties && \
		echo "s3.path.access:true" >> env.properties && \
		echo "s3.bucket.assets:dev-$(FEATURE)-assets" >> env.properties && \
		echo "sqs.events.assets:dev-$(FEATURE)-assets-events-queue" >> env.properties && \
		echo "testing.db.dbname:$(TESTDBNAME)" >> env.properties && \
		echo "testing.s3.bucket.assets:testing-$(FEATURE)-assets" >> env.properties && \
		echo "testing.sqs.events.assets:testing-$(FEATURE)-assets-events-queue" >> env.properties

start-e2e-env:
	@expected="$$(docker compose -f $(E2E_COMPOSE_FILE) config --services 2>/dev/null | sort)"; \
	running="$$(docker compose -f $(E2E_COMPOSE_FILE) ps --status running --services 2>/dev/null | sort)"; \
	if [ "$$running" = "$$expected" ]; then \
		echo "E2E docker compose is running, it will be restarted"; \
		docker compose -f $(E2E_COMPOSE_FILE) down -v; \
		docker compose -f $(E2E_COMPOSE_FILE) up -d --wait; \
	else \
		echo "E2E docker compose is not running. Starting it..."; \
		docker compose -f $(E2E_COMPOSE_FILE) up -d --wait; \
	fi

stop-e2e-env:
	@docker compose -f $(E2E_COMPOSE_FILE) down -v

run-e2e: start-e2e-env #HELP# Run end2end testing
	@make create-resources FEATURE=e2e DBNAME=demo_e2e POSTGRES_PORT=2345 LOCALSTACK_PORT=4444
	@SERVER_PORT=7070 \
		MANAGEMENT_SERVER_PORT=7070 \
		SPRING_DATASOURCE_HOST=localhost \
		SPRING_DATASOURCE_PORT=2345 \
		SPRING_DATASOURCE_DBNAME=demo_e2e \
		SPRING_DATASOURCE_USERNAME=admin \
		SPRING_DATASOURCE_PASSWORD=secret \
        AWS_REGION=us-east-1 \
        AWS_ENDPOINT_URL=http://localhost:4444 \
        AWS_ACCESS_KEY_ID=test \
        AWS_SECRET_ACCESS_KEY=test \
        AWS_S3_PATH_STYLE_ACCESS=true \
        AWS_S3_BUCKET=testing-e2e-assets \
        AWS_SQS_ASSETS_EVENTS_QUEUE=testing-e2e-assets-events-queue \
		./src/e2e/run-e2e.sh
	@docker compose -f $(E2E_COMPOSE_FILE) down -v

build: #JVM# build application
	@mvn clean && mvn verify

run: #JVM# run application (built by `build` goal) using spring-boot maven plugin
	@AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_S3_PATH_STYLE_ACCESS=true mvn spring-boot:run

build-image: #JVM# build docker image
	@mvn clean && mvn -DskipTests=true install
	@docker build -f ./Dockerfile -t sjexpossdd/openspec-demo:$(FEATURE) .

run-image: #JVM# run image (built by `build-image` goals) in docker container
	@docker run --rm --name tested-service --network host \
               -e JAVA_XMS=256m \
               -e JAVA_XMX=1g \
               -e SERVER_PORT=$(SERVER_PORT) \
			   -e MANAGEMENT_SERVER_PORT=$(SERVER_PORT) \
               -e SPRING_DATASOURCE_HOST=$(POSTGRES_HOST) \
               -e SPRING_DATASOURCE_PORT=$(POSTGRES_PORT) \
               -e SPRING_DATASOURCE_DBNAME=$(DBNAME) \
               -e SPRING_DATASOURCE_USERNAME=develop \
               -e SPRING_DATASOURCE_PASSWORD=develop \
               -e AWS_REGION=us-east-1 \
               -e AWS_ENDPOINT_URL=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) \
               -e AWS_ACCESS_KEY_ID=test \
               -e AWS_SECRET_ACCESS_KEY=test \
               -e AWS_S3_PATH_STYLE_ACCESS=true \
               -e AWS_S3_BUCKET=testing-$(FEATURE)-assets \
               -e AWS_SQS_ASSETS_EVENTS_QUEUE=testing-$(FEATURE)-assets-events-queue \
              sjexpossdd/openspec-demo:$(FEATURE)

native-tests: #NATIVE# run native tests
	@mvn clean && mvn -PnativeTest test

native-build: #NATIVE# build native executable
	@mvn clean && mvn -Pnative native:compile

native-run: #NATIVE# run native application (built by `native-build` goal)
	@SERVER_PORT=$(SERVER_PORT) \
		MANAGEMENT_SERVER_PORT=$(SERVER_PORT) \
		SPRING_DATASOURCE_HOST=$(POSTGRES_HOST) \
		SPRING_DATASOURCE_PORT=$(POSTGRES_PORT) \
		SPRING_DATASOURCE_DBNAME=$(DBNAME) \
		SPRING_DATASOURCE_USERNAME=develop \
		SPRING_DATASOURCE_PASSWORD=develop \
        AWS_REGION=us-east-1 \
        AWS_ENDPOINT_URL=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) \
        AWS_ACCESS_KEY_ID=test \
        AWS_SECRET_ACCESS_KEY=test \
        AWS_S3_PATH_STYLE_ACCESS=true \
        AWS_S3_BUCKET=testing-$(FEATURE)-assets \
        AWS_SQS_ASSETS_EVENTS_QUEUE=testing-$(FEATURE)-assets-events-queue \
		target/openspec-demo

native-build-image: #NATIVE# build docker image with native executable
	@docker build -f ./Dockerfile.native -t sjexpossdd/openspec-demo:native-$(FEATURE) .

native-run-image: #NATIVE# run native image (built by `native-build-image`) in docker container
	@docker run --rm --name tested-service --network host \
               -e SERVER_PORT=$(SERVER_PORT) \
			   -e MANAGEMENT_SERVER_PORT=$(SERVER_PORT) \
               -e SPRING_DATASOURCE_HOST=$(POSTGRES_HOST) \
               -e SPRING_DATASOURCE_PORT=$(POSTGRES_PORT) \
               -e SPRING_DATASOURCE_DBNAME=$(DBNAME) \
               -e SPRING_DATASOURCE_USERNAME=develop \
               -e SPRING_DATASOURCE_PASSWORD=develop \
               -e AWS_REGION=us-east-1 \
               -e AWS_ENDPOINT_URL=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) \
               -e AWS_ACCESS_KEY_ID=test \
               -e AWS_SECRET_ACCESS_KEY=test \
               -e AWS_S3_PATH_STYLE_ACCESS=true \
               -e AWS_S3_BUCKET=testing-$(FEATURE)-assets \
               -e AWS_SQS_ASSETS_EVENTS_QUEUE=testing-$(FEATURE)-assets-events-queue \
              sjexpossdd/openspec-demo:native-$(FEATURE)

print-sqs: #SQS# Show all queues
	@AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_DEFAULT_REGION=us-east-1 aws --endpoint-url=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) sqs list-queues --output table --no-cli-pager

print-sqs-msg: #SQS# Show messages in queue (up to 10)
ifeq ($(QUEUE_URL),)
	@$(eval QUEUE_URL := $(shell read -p "QUEUE_URL: " input; echo $$input))
endif
	@AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_DEFAULT_REGION=us-east-1 aws --endpoint-url=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) sqs receive-message --max-number-of-messages 10 --visibility-timeout 1 --query "Messages[*].MessageId" --queue-url "$(QUEUE_URL)" --output table --no-cli-pager

print-sqs-msg-body: #SQS# Show SQS message body
ifeq ($(QUEUE_URL),)
	@$(eval QUEUE_URL := $(shell read -p "QUEUE_URL: " input; echo $$input))
endif
ifeq ($(MSG_ID),)
	@$(eval MSG_ID := $(shell read -p "MESSAGE_ID: " input; echo $$input))
endif
	@AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_DEFAULT_REGION=us-east-1 aws --endpoint-url=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) sqs receive-message --max-number-of-messages 10 --visibility-timeout 1 --query "Messages[?MessageId=='$(MSG_ID)'].Body" --queue-url "$(QUEUE_URL)" --output table --no-cli-pager

print-sss: #SSS# Show all S3 buckets
	@AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_DEFAULT_REGION=us-east-1 aws --endpoint-url=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) s3api list-buckets --query 'Buckets[].Name' --output table

copy-sss: #SSS# Copy a local file to S3
ifeq ($(SOURCE_FILE),)
	@$(eval SOURCE_FILE := $(shell read -p "LOCAL FILE: " input; echo $$input))
endif
ifeq ($(BUCKET),)
	@$(eval BUCKET := $(shell read -p "BUCKET: " input; echo $$input))
endif
ifeq ($(KEY_OBJ),)
	@$(eval KEY_OBJ := $(shell read -p "KEY: " input; echo $$input))
endif
	@AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_DEFAULT_REGION=us-east-1 aws --endpoint-url=http://$(LOCALSTACK_HOST):$(LOCALSTACK_PORT) s3 cp $(SOURCE_FILE) s3://$(BUCKET)/$(KEY_OBJ)
