# EdgeMesh — Setup, Gitignore & Multi-Machine Portability Rules

Applies whenever adding dependencies, environment variables, generated files, build outputs, or documentation.

## Multi-Machine Portability Contract

This repository is developed across multiple machines (e.g., lab PCs and primary workstation) via GitHub. Any developer or agent cloning `https://github.com/DevanshGupta099/EdgeMesh` on a fresh machine must be able to reach a working stack by following `docs/SETUP.md` alone.

- **Whenever you add a new environment variable:** Add it with a safe local default and comment to `.env.example` AND document it in `docs/SETUP.md`.
- **Whenever you add a new gitignored directory or generated artifact:** Add the ignore pattern to `.gitignore` AND document how it is regenerated on a fresh machine in `docs/SETUP.md` (Section 1: Gitignored Artifacts Inventory).
- **Whenever you add or change a local port, Docker service, or CLI requirement:** Update `infra/docker-compose.yml`, `.env.example`, and `docs/SETUP.md` together.
- **Never commit machine-local absolute paths** (such as `C:\Users\...` or `local.properties` SDK paths) into tracked project code, configs, or scripts.
- **Always provide cross-shell safe instructions** in docs (Windows Command Prompt `cmd` + PowerShell + macOS/Linux bash), remembering that corporate/university Windows machines may restrict PowerShell execution.
