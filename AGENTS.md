# Vigo Backend Agent Guidelines

## Scope and Communication

- These guidelines apply to the entire repository. Read any additional `AGENTS.md` files in relevant subdirectories.
- Communicate and summarize results in Vietnamese unless the user requests another language.
- Read the relevant source code before editing. Prefer small changes within the requested scope.
- Preserve the user's existing changes. Do not commit, push, or deploy unless requested.

## Using Skills

- Use the repository skills in `.agents/skills/` when their purpose matches the task. If the user explicitly names a skill, read and apply it.
- Before using a skill, read its `SKILL.md`. Follow relevant references only as needed; do not load every skill for every task.
- Briefly tell the user which skills you are applying and why when first using them in the conversation.
- Apply skill guidance within the user's requested scope and existing authorization. System, developer, and explicit user instructions take precedence over skill guidance.
- Adapt examples to this project's Java 21, Spring Boot, MongoDB, JUnit 5, and Maven stack. Do not copy unrelated JavaScript tooling or assume a tool from an example is installed.
- If a required skill or referenced resource is missing, report it clearly. Continue independent work where possible, and do not claim to have followed unavailable instructions.

| Skill | When to apply |
| --- | --- |
| [context-engineering](.agents/skills/context-engineering/SKILL.md) | When starting a session, switching tasks, configuring agent instructions, or refreshing stale project context. |
| [planning-and-task-breakdown](.agents/skills/planning-and-task-breakdown/SKILL.md) | When turning requirements into ordered tasks, estimating scope, or organizing work that is too large to implement directly. |
| [incremental-implementation](.agents/skills/incremental-implementation/SKILL.md) | When implementing changes across multiple files, executing a plan, or delivering a large feature in small, verifiable slices. |
| [test-driven-development](.agents/skills/test-driven-development/SKILL.md) | When implementing logic, fixing bugs, changing behavior, or adding tests. Use the red-green-refactor cycle and reproduce bugs before fixing them. |
| [security-and-hardening](.agents/skills/security-and-hardening/SKILL.md) | When handling untrusted input, authentication, authorization, sessions, data storage, external integrations, personal data, or dependency security. |
| [code-review-and-quality](.agents/skills/code-review-and-quality/SKILL.md) | When reviewing code, diffs, or pull requests, including your own code, and before merging changes. |
| [ci-cd-and-automation](.agents/skills/ci-cd-and-automation/SKILL.md) | When creating or modifying CI/CD pipelines, automated checks, CI test execution, or deployment automation. |
| [shipping-and-launch](.agents/skills/shipping-and-launch/SKILL.md) | When preparing a production release, checking launch readiness, setting up monitoring, or planning staged rollouts and rollback. |

For a substantial feature, combine planning, incremental implementation, and test-driven development as applicable. Apply security guidance to the affected boundaries and review the resulting code. Use CI/CD and launch skills when the requested work includes those stages. For documentation-only edits, select the relevant guidance without adding application tests or release steps.

## Technology and Current State

- Java 21, Spring Boot 4.1.1, and Maven Wrapper. Use `pom.xml` as the source of truth for dependencies and versions.
- Existing dependencies include Spring MVC, Spring Data MongoDB, Spring Security, OAuth2 Client, Jakarta Validation, JJWT, and Lombok.
- Base package: `com.vigo_be`. Entry point: `src/main/java/com/vigo_be/VigoBeApplication.java`.
- `src/main/java/com/vigo_be/config/SecurityConfig.java` and `CorsConfig.java` are currently empty classes. Neither file defines custom security or CORS configuration yet.
- Existing test: `src/test/java/com/vigo_be/VigoBeApplicationTests.java`, using JUnit 5 and `@SpringBootTest` to check application context initialization.
- `Dockerfile` is currently empty and does not define a container build process.

## Structure and Code Conventions

- Application code belongs in `src/main/java/com/vigo_be/`; configuration belongs in `src/main/resources/`.
- Tests belong in `src/test/java/`, mirroring the package of the code under test.
- Follow existing formatting: 4 spaces for indentation, PascalCase for classes, and camelCase for methods and variables.
- When adding APIs, separate controller, service, and repository responsibilities as needed. Do not create unused layers in advance.
- Prefer constructor injection and existing dependencies before adding libraries.
- Validate input with Jakarta Validation where appropriate. Keep HTTP status codes and error responses consistent with related APIs.
- Do not rename packages, upgrade dependencies, or perform broad refactoring outside the task scope.

## Environment Configuration

- `application.properties` currently selects the `dev` profile and the `/api` context path.
- Environment-specific configuration lives in `application-dev.properties` and `application-prod.properties`.
- Refer to `.env.example` for these variables: `PORT`, `MONGODB_URI`, `MONGODB_DATABASE`, `JWT_SECRET`, `JWT_ACCESS_EXPIRATION`, and `JWT_REFRESH_EXPIRATION`.
- The `dev` profile imports an optional `.env` file from the working directory using `spring.config.import=optional:file:.env[.properties]`. Run Maven and the IDE application from the repository root to use this file.
- Local `.env` files use Java properties syntax: `KEY=value`, without wrapping values in quotes or adding `export`. Spring reads these entries as configuration properties; it does not add them to the shell environment. Shell/IDE environment variables take precedence over the local file.
- The `prod` profile does not import `.env`. Supply production variables through the shell, IDE, or deployment environment.
- Do not include secrets in source code, documentation, logs, or responses. Use placeholders in configuration examples.
- Do not broaden API access or CORS permissions just to make a test pass. When changing authentication, test both allowed and denied cases.

## Development Commands

Run these commands from the repository root in PowerShell on Windows, with JDK 21 and the required environment variables configured:

| Purpose | Command |
| --- | --- |
| Check Maven and Java | `.\mvnw.cmd -v` |
| Compile | `.\mvnw.cmd compile` |
| Run all tests | `.\mvnw.cmd test` |
| Run a specific test | `.\mvnw.cmd "-Dtest=VigoBeApplicationTests" test` |
| Verify and package | `.\mvnw.cmd verify` |
| Run the application with the dev profile | `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"` |

On Linux/macOS, replace `.\mvnw.cmd` with `./mvnw`. Maven Wrapper may need network access to download Maven and dependencies on the first run.

## Change Verification

- For behavior changes or bug fixes, add meaningful tests for the affected behavior. Run relevant tests first and broaden verification as needed.
- Spring context initialization tests may depend on environment configuration and MongoDB. If they fail, distinguish configuration or infrastructure issues from source code issues and clearly report the cause.
- Documentation-only changes do not require the full application test suite. Check the content, paths, and documented commands.
- Do not edit output in `target/` or other generated files directly to resolve build failures.
- When handing off work, briefly state what changed, which verification commands ran, and what remains unverified. Do not report tests as passing unless they were run.
