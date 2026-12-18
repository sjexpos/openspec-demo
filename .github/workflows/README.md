# GitHub Workflows

## WorkflowCI (`wf-ci.yaml`)

Reusable CI workflow (`workflow_call`) that builds, tests, analyzes, and optionally publishes Docker images.

```mermaid
flowchart TD
    start([workflow_call]) --> check

    subgraph Static["Static Analysis"]
        check["🔎 Check styling<br/>mvn spotless:check"]
    end

    subgraph BuildTest["Build & Test"]
        build["🏗️ Build code<br/>mvn install"]
        unit["🧪 Run Unit Tests"]
        int["⚙️ Run Integration Tests<br/>postgres + localstack"]
        pitest["Run Mutation Tests<br/>pitest"]
    end

    subgraph Quality["Quality & Reports"]
        sonar["🔍 SonarQube Scan"]
        vuln["🔎 Vulnerability Scan<br/>Snyk maven"]
        site["🌐 Build site reports"]
        cov["📤 Publish coverage<br/>Codecov"]
        rep["📤 Publish reports<br/>GitHub Pages"]
    end

    subgraph Docker["Docker"]
        buildimg["🐳 Create & publish docker image<br/>matrix DOCKER_IMAGES"]
        scanimg["🔎 Docker vulnerability Scan"]
        testimg["⚙️ Test docker images<br/>verify-images.yaml"]
    end

    cleanup["🧹 Delete unused artifact"]

    check --> build --> unit --> int --> pitest
    check --> sonar
    pitest --> sonar
    pitest --> vuln
    sonar --> site
    pitest --> site
    site --> cov
    site --> rep
    sonar --> buildimg
    vuln --> buildimg
    buildimg --> scanimg
    buildimg --> testimg

    build -.-> cleanup
    unit -.-> cleanup
    int -.-> cleanup
    pitest -.-> cleanup
    site -.-> cleanup
    cov -.-> cleanup
    buildimg -.-> cleanup
```

### Conditional behavior

- `create-site` runs `mvn site`, and `publish-reports` runs only on `DEFAULT_BRANCH`.
- `build-docker-image` and `run-docker-vulnerability-scan` skip steps when `matrix.file == '_'` (no images configured).
- `test-docker-image` reuses `verify-images.yaml` with `secrets: inherit`.
- `delete-unused-artifact` waits for every job producing artifacts and deletes them.
