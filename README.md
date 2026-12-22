
# Openspec Demo

[![GitHub release](https://img.shields.io/github/release/sjexpos/openspec-demo.svg?style=plastic)](https://github.com/sjexpos/openspec-demo/releases/latest)
[![CI workflow](https://img.shields.io/github/actions/workflow/status/sjexpos/openspec-demo/ci.yaml?branch=main&label=ci&logo=github&style=plastic)](https://github.com/sjexpos/openspec-demo/actions?workflow=CI)
[![Codecov](https://img.shields.io/codecov/c/github/sjexpos/openspec-demo?logo=codecov&style=plastic)](https://codecov.io/gh/sjexpos/openspec-demo)
[![Issues](https://img.shields.io/github/issues-search/sjexpos/openspec-demo?query=is%3Aopen&label=issues&style=plastic)](https://github.com/sjexpos/openspec-demo/issues)
[![Commits](https://img.shields.io/github/last-commit/sjexpos/openspec-demo?logo=github&style=plastic)](https://github.com/sjexpos/openspec-demo/commits)

[![Docker pulls](https://img.shields.io/docker/pulls/sjexpossdd/openspec-demo?logo=docker&style=plastic)](https://hub.docker.com/r/sjexpossdd/openspec-demo)
[![Docker size](https://img.shields.io/docker/image-size/sjexpossdd/openspec-demo?logo=docker&style=plastic)](https://hub.docker.com/r/sjexpossdd/openspec-demo/tags)


## 📋 Overview

This repository is a demo to learn OpenSpec framework and IA Agents. The application is a microservice which handles products in a cannabis e-commerce.

### 🏗️ Architecture

The system follows **Domain-Driven Design (DDD)** principles with a clean, layered architecture:

```
┌─────────────────────────────────────────────────────────┐
│                    Presentation Layer                   │
│  ┌───────────────────────────────────────────────────┐  │
│  │              SpringBoot Controllers               │  │
│  │                     (REST API)                    │  │
│  └───────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────┘
┌─────────────────────────────────────────────────────────┐
│                   Application Layer                     │
│  ┌───────────────────────────────────────────────────┐  │
│  │              Services & Use Cases                 │  │
│  │     (addressService, dispensaryService, etc.)     │  │
│  └───────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────┘
┌─────────────────────────────────────────────────────────┐
│                     Domain Layer                        │
│  ┌───────────────────────────────────────────────────┐  │
│  │         Domain Models & Business Logic            │  │
│  │      (Address, Dispensary, LicenseStatus)         │  │
│  └───────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────┘
┌─────────────────────────────────────────────────────────┐
│                  Infrastructure Layer                   │
│  ┌─────────────────────┐    ┌────────────────────────┐  │
│  │   PostgreSQL        │    │      Hibernate ORM     │  │
│  │   (Database)        │    │    (Data Access)       │  │
│  └─────────────────────┘    └────────────────────────┘  │
└─────────────────────────────────────────────────────────┘
```

### 🛠️ Technologies

#### Backend
- **Java 25** - Server-side runtime and type safety
- **SpringBoot** - Web and application framework for REST API
- **Hibernate ORM** - Type-safe database client 
- **Flyway** - database script migrations
- **PostgreSQL** - Primary database for data persistence
- **JUnit** - Unit and integration testing framework
- **AWS SDK v2 (S3)** - Object storage via injectable `S3Client` and `S3Presigner` beans
- **Spring Cloud AWS 4.1.x (S3 + SQS)** - Managed async clients (`S3AsyncClient`,
  `SqsAsyncClient`) plus one ordered `SqsMessageListenerContainer<S3Event>` for asset events

#### AWS configuration (`spring.cloud.aws.*` + slim `aws.*` properties)

Region, endpoints, path-style access and credentials come from the Spring Cloud AWS library
keys (`src/main/resources/application.yml`, all env-driven). Credentials are never configured:
the SDK default chain applies (IAM role/IRSA in prod, `AWS_ACCESS_KEY_ID` /
`AWS_SECRET_ACCESS_KEY=test` env vars in tests).

| Property | Env var | Default | Purpose |
|----------|---------|---------|---------|
| `spring.cloud.aws.region.static` | `AWS_REGION` | `us-east-1` | Region for all clients |
| `spring.cloud.aws.endpoint` | `AWS_ENDPOINT_URL` | *(empty = real AWS)* | Global endpoint override (LocalStack) |
| `spring.cloud.aws.s3.endpoint` | `AWS_ENDPOINT_URL_S3` | *(falls back to global)* | S3 endpoint override wins over global |
| `spring.cloud.aws.s3.path-style-access-enabled` | `AWS_S3_PATH_STYLE_ACCESS` | `false` | Path-style addressing (LocalStack needs `true`) |
| `spring.cloud.aws.sqs.endpoint` | `AWS_ENDPOINT_URL_SQS` | *(falls back to global)* | SQS endpoint override wins over global |
| `spring.cloud.aws.sqs.observation-enabled` | — | `true` | Micrometer observation on the container (library default is `false`) |
| `spring.cloud.aws.sqs.listener.*` | `AWS_SQS_*` | see `application.yml` | Concurrency, poll size/timeout, backoff, auto-startup |
| `aws.s3.bucket` | `AWS_S3_BUCKET` | `develop-assets` | Domain assets bucket |
| `aws.s3.presign-ttl` | `AWS_S3_PRESIGN_TTL` | `PT15M` | Presigned-URL lifetime |
| `aws.sqs.assets-events-queue` | `AWS_SQS_ASSETS_EVENTS_QUEUE` | `develop-assets-events-queue` | Queue the container listens to |
| `aws.sqs.acknowledgement-interval` | `AWS_SQS_ACK_INTERVAL` | `PT3S` | Batch-ack interval (`ON_SUCCESS` + `ORDERED`) |
| `aws.sqs.acknowledgement-threshold` | `AWS_SQS_ACK_THRESHOLD` | `10` | Batch-ack size |
| `aws.sqs.api-call-timeout` | `AWS_SQS_API_CALL_TIMEOUT` | `PT1.5S` | `SqsAsyncClient` API call timeout via customizer |

LocalStack workflow (no code changes to switch LocalStack ↔ AWS):

```bash
docker compose up            # starts PostgreSQL + LocalStack (bucket + queues bootstrap included)
AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_ENDPOINT_URL=http://localhost:4566 AWS_S3_PATH_STYLE_ACCESS=true mvn spring-boot:run   # run against LocalStack
```

The S3 → SQS fan-out (`develop-assets` bucket → `develop-assets-events-queue`, DLQ +
redrive `maxReceiveCount: 5`) is provisioned by `localstack-resources.yml`. The
`SqsMessageListenerContainer<S3Event>` consumes it with ordered batch acknowledgement,
throughput-adaptive backpressure and virtual-thread execution; the `AssetEventsListener`
seam only logs receipt (business confirmation lives in the consumer story).

### 📁 Folder Structure

```
openspec-demo/
├── 📁 src/
|   ├── 📁 main/
|   |   ├── 📁 java/
│   |   |   └── 📁 com/example/demo/
│   |   |       ├── 📁 presentation/      # Controllers & Routes
│   |   |       │   ├── 📁 controllers/   # REST API controllers
│   |   |       │   └── 📁 api/           # HTTP request handlers and controllers
│   |   |       │       └── 📁 model/     # Http request/response DTOs
│   |   |       ├── 📁 application/       # Application services
│   |   |       │   ├── 📁 exceptions/    # Business errors
│   |   |       │   └── 📁 services/      # Business logic services interfaces
│   |   |       │       └── 📁 impl/      # Business logic services implementations
│   |   |       ├── 📁 domain/            # Domain layer
│   |   |       │   ├── 📁 models/        # Domain entities
│   |   |       │   └── 📁 repositories/  # Repository interfaces
│   |   |       ├── 📁 infrastructure/    # Infrastructure layer
│   |   |       │   ├── 📁 adapters/      # third-party access implementations, and repositories implementation
|   |   |       |   ├── 📁 storage/          # storage adapters (e.g. `S3BlobStorageAdapter` implements the `BlobStorage` port)
│   |   |       │   └── 📁 config/        # SpringBoot setup
│   |   |       └── DemoApplication       # Application entry point
|   |   └── 📁 resources/ 
|   |       └── application.yml           # Springboot properties for development
|   ├── 📁 test/
|   |   ├── 📁 java/
|   |   |   └── 📁 com/example/demo/
|   |   |       ├── 📁 application/
|   |   |       |   └── 📁 services/      # Unit tests (with mocked dependencies) for services and use cases
|   |   |       ├── 📁 presentation/
|   |   |       |   └── 📁 controllers/   # Unit tests (with mocked dependencies) for REST API controllers
|   |   |       └── 📁 integration/
|   |   |           ├── 📁 endpoints/     # Full integration tests for http endpoints
|   |   |           └── 📁 repositories/  # Repository tests with real postgres and rollback between tests
|   |   └── 📁 resources/ 
|   |       └── application.yml           # Springboot properties for unit and integration tests
|   └── 📁 site/
|       ├── site.xml                      # site maven plugin configuration
|       └── sonar-report.groovy           # Groovy script to add sonar report in site generation
│
├── 📁 support/                           # Development and CI helper scripts
|   ├── 📁 wiremock/                      # wiremock configuration for development external services
|   |    └── 📁 oauth0mock                # mocked endpoint for OAuth0 services 
|   ├── dev-run-e2e.sh                    # Start application from jar file and run end to end tests
|   ├── dev-sonar-init.sh                 # Sonar container initialization
|   ├── dev-tools.yml                     # Docker compose with dev tools
|   ├── docker-compose-ci-itests.yml      # Services containerization which are run in github workflow wf-ci.yaml
|   ├── docker-compose-dev.yml            # Services containerization which are run for local development
|   ├── docker-compose-e2e.yml            # Services containerization which are run for end2end testing (locally and CI)
|   ├── docker-compose-factory.yml        # Services containerization which are run for Agentic factories
|   ├── e2e-runner-cmd.sh                 # Scrit which runs inside Robot container which is trigered from `e2e-runner.sh`
|   ├── e2e-runner.sh                     # Script to start Robot framework in docker and run end 2 end tests (locally and CI)
|   ├── external-services.yml             # Docker compose with external services which are used by the application in runtime (real and mocked)
|   ├── localstack-resources.yml          # AWS Cloud Formation stack with resource for development
|   ├── postgres-database.sql             # SQL script to create tables
|   ├── postgres-users.sql                # SQL script to create users
|   ├── requirements.txt                  # Python libraries which are installed inside Robot container
|   └── wait-for-it.sh                    # Helper script to wait for a service is running
│
├── 📁 docs/                              # Project documentation
|   ├── backend-standards.md              # All backend rules to apply when a feature is developed
│   ├── data-model.md                     # Data model and entity documentation
│   └── documentation-standards.md        # Rules to apply when this documentation is updated
│
├── 📁 flyway/                            # Flyway database scripts migration
|
├── 📁 openspec/                          # OpenSpec structure
|   ├── 📁 schemas
|   |   └── be-user-story                 # Custom OpenSpec schema (support for extended testing tasks)
|   ├── 📁 changes                        # OpenSpec historical specifications
|   └── config.yaml                       # OpenSpec configuration file 
│
├── 📁 .agents/                           # Reusable agentic artifacts
|   └── 📁 skills                         # All available skills in the project
│
├── 📁 .opencode/                         # Opencode project configuration
|   ├── 📁 commands                       # Openspec commands (symlinks to `./openspec/commands`)
|   ├── 📁 openspec                       # Agents, commands and skills to support Agentic Spec Driven Development
|   ├── 📁 skills                         # Openspec skills (symlinks to `./openspec/skills`)
|   └── opencode.json                     # OpenCode configuration (symlink to `./openspec/opencode.json`)
│
├── 📁 .claude/                           # Claude project configuration
|   ├── 📁 agents                         # Openspec agents (symlinks to `./openspec/agents`)
|   ├── 📁 commands                       # Openspec commands (symlinks to `./openspec/commands`)
|   ├── 📁 openspec                       # Agents, commands and skills to support Agentic Spec Driven Development
|   └── 📁 skills                         # Openspec skills (symlinks to `./openspec/skills`)
│
├── AGENTS.md                             # Agent agnostic instructions file
├── CLAUDE.md                             # Claude Code instructions file
├── .coderabbit.yaml                      # Coderabbit code review configuration for Github
├── Dockerfile                            # Containerization for this application
├── Dockerfile.native                     # Containerization for this application (native version)
├── Makefile                              # Make configuration with goals for common tasks
├── LICENSE                               # License file
├── license-header.txt                    # Header to use in all java source files
├── pom.xml                               # Apache Maven configuration file
├── spotbugs-exclude.xml                  # Spotbugs tool configuration file
└── README.md                             # This file
```

## 🤖 Agentic layer

- **[OpenSpec](https://github.com/Fission-AI/OpenSpec)** - Spec Driven Development framework v1.10.0
- **[OpenCode](https://github.com/anomalyco/opencode)** - Agent tool
  - [Subagents Monitor for OpenCode](https://github.com/Joaquinvesapa/sub-agent-statusline)
- **[CodeRabbit](https://www.coderabbit.ai/)** - agentic review on pull requests

### Jira MCP

This project uses a [local MCP](https://github.com/sooperset/mcp-atlassian) to connect to Jira Cloud. OpenCode configuration is expecting the following environment variables:

```text
JIRA_USERNAME=
JIRA_API_TOKEN=
CONFLUENCE_USERNAME=
CONFLUENCE_API_TOKEN=
```

### How to use

There are two main agents, `product-strategy-analyst` and `opsx-orchestrator`. Both agent can be chosen from the agentic tools OpenCode or Claude Code, orchestrator is default one.

#### Improve Jira User Story

The agent `product-strategy-analyst` picks up user stories from a Jira which are short requirement description, and enrich it to get a detailed user story with technical information and acceptance criteria.
After this agent runs, the user story will have two tagged sections in the description, **Original** and **Enhanced**. And it also stores a copy of the enhanced version in a local folder tmp.

```prompt
enrich KAN-123
```
or Spanish
```prompt
enriquecer KAN-123
```

This prompt is enough to trigger an user story improvement.

#### Implement Jira User Story.

The agent `opsx-orchestrator` will guide you for a Spec Drive Development process which can be manual (default) or automatic. The process can be showed like following chart:

```mermaid
flowchart TD
    A(Refined User Story) -->|/opsx:new| B
    B(OpenSpec folder) -->|/opsx:propose| C
    C(Proposal artifact) -->|/opsx:design| D
    C(Proposal artifact) -->|/opsx:spec| E
    D(Design artifact) --> F
    E(Spec artifact) --> F
    F{ } -->|/opsx:tasks| G
    G(Tasks artifact) -->|/opsx:apply| H
    H(Code artifact) -->|/opsx:verify| I
    I(Verify report) -->|/code-review| J
    J(Code review report) -->|/opsx:archive| K
    K(Feature Ready) -->|git commit| L
    L(PR)
```

The `new` command creates a couple of folder which will have all OpenSpec generated documents. The `propose` command reads the refined user story (it is the output of agent `product-strategy-analyst`) and will create a proposal markdown file. Next 2 command (`design` and `spec`) will pick up the proposal and will create design and specification markdown files (both documents can be created in parallel). When design and spec files are created, the command `tasks` will create a tasks markdown file with all tasks to be done to implement the feature. `Apply` command will pick up the list of tasks and execute them one by one.
`Verify` command will analyse if the implemente code matches with the definition in files propose, design, spec and tasks.
`Code-review` command will check if the generated code fulfills best practices. And the last command `archive` merges all generated documentation with previuos feature documentation.

The `apply` command will do:
- branch
- tests (unit and integration)
- documentation
- code
- testing reports
- specification updates

and it will generate the following documents:
- proposal.md
- tasks.md
- design.md
- spec.md
- apply-progress.md
- archive-report.md
- unit-test-and-db-verification.md
- manual-curl-verification.md

There are 3 meta-commands (new, ff, continue) which are shortcut and allows us to go forward in the process.

```mermaid
flowchart TD
    A(Refined User Story) -->|/opsx:new| B
    B(OpenSpec folder) -->|/opsx:continue| C
    C(Proposal artifact) -->|/opsx:continue| D
    C(Proposal artifact) -->|/opsx:continue| E
    D(Design artifact) --> F
    E(Spec artifact) --> F
    F{ } -->|/opsx:continue| G
    G(Tasks artifact) -->|/opsx:continue| H
    H(Code artifact) -->|/opsx:continue| I
    I(Verify report) -->|/opsx:continue| J
    J(Code review report) -->|/opsx:continue| K
    K(Feature Ready) -->|git commit| L
    L(PR)
```

If we want agent `opsx-orchestrator` to guide us through the workflow, we should write a prompt like:

```prompt
implement tmp/<enriched user story file> using SDD
```
or Spanish
```prompt
implementar tmp/<enriched user story file> usando SDD
```
and the agent will start the process and will stop after run each step

Otherwise, if we want agent `opsx-orchestrator` to run the workflow for us:

```prompt
implement tmp/<enriched user story file> using automtic SDD
```
or Spanish
```prompt
implementar tmp/<enriched user story file> usando SDD automatico
```
and the agent will start the workflow running one step behind the other. It will stop when the feature is ready or un unrecoverable error happens. If the agent reaches feature ready state, you will be able to read the reports, and if you agree, you will create the PR. If you disagree, you can ask for changes and the agent will update proposal and rerun the workflow.

The feature implementation has an extra and automatic code-review by CodeRabbit when the CI process run.
