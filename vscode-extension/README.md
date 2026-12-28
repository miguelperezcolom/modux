# Modux for VS Code

Model your system in a diagram, as files in your repository, and generate a Spring Boot application from it.

- **Modux: New Model** on a folder creates the model and opens a first view. Ticked as it comes, it can be checked and run.
- Any `*.modux-view.yaml` opens in the graphical editor. It writes the model in `modux/` or `.modux/`, and saves by itself.
- **Modux: Find an Element** goes to an element by its name, in a view that shows it.
- **Go to its code** in the properties of an element opens its classes; **Show in Modux Diagram** on a class goes back.
- **Check** lists in Problems what `modux:validate` finds. **Run** generates the application and starts it.

Checking and running need JDK 21 and Maven, and Docker to run on this machine. Documentation: <https://modux.mateu.io>.

## Building it

```sh
(cd ../editor && npm ci && npm run build)   # the editor it packages
npm ci
npm test
npm run package                             # dist/modux-vscode.vsix
code --install-extension dist/modux-vscode.vsix
```
