# CAS lookup and import

Look up substances in CAS Common Chemistry, preview their structures, and import them as Avogadro molecule definitions.

## Setup

### Minecraft

Run `/avogadro cas configure` to enter your personal API key in a masked prompt. Use `/avogadro cas help` to list commands.

### Standalone CLI

Launch the tool from the **source distribution**:

- **Windows:** `avogadro-cas.cmd`
- **Linux/macOS:** `sh avogadro-cas`

The launcher opens an interactive console. Type `help` for commands or `exit` to close it. The `cas` prefix is optional: `search aspirin` and `cas search aspirin` are equivalent.

On first use, the launcher prepares the Java authoring classpath using Gradle and Java 25. Internet access is required for setup. It does not launch Minecraft or bundle Minecraft binaries.

Paths are relative to the working directory. Run from your game directory to use that installation, or supply `--directory` to choose another definition output folder. Credentials and cached responses still use the working directory.

## API keys

Use `configure` to enter your key without displaying it. Alternatively:

- Set `CAS_API_KEY` before starting Minecraft or the CLI.
- Put only the key in `config/avogadro/cas-api-key`.

The environment variable takes precedence over the key file. Never paste a key into chat or include it in a command argument. Tokens are personal; renew access through CAS when yours expires.

Commands run locally. Your key is sent to CAS, never to a Minecraft server.

## In-game commands

```text
/avogadro cas help
/avogadro cas configure
/avogadro cas search <query> [--page <number>]
/avogadro cas names <CAS RN>
/avogadro cas preview <CAS RN>
/avogadro cas import <CAS RN> [options]
/avogadro cas import-list <file | JSON array> [options]
/avogadro cas status
/avogadro cas cancel
/avogadro cas cache open
/avogadro cas cache clear --yes
```

## CLI commands

Enter these inside the interactive console. Each command accepts an optional leading `cas`, except the console's `exit` command.

```text
help
configure
search <query> [--page <number>]
names <CAS RN>
preview <CAS RN>
import <CAS RN> [options]
import-list <file | JSON array> [options]
status
cancel
cache open
cache clear --yes
exit
```

`preview` prints the validated molecule definition in the CLI. In Minecraft, it opens the molecule viewer.
Previews and imports use Avogadro’s neutral reference atoms for nuclear and electron-shell details, with explicit isotope labels from the structure where available.

## Import options

| Option                       | Purpose                                                                             |
| ---------------------------- | ----------------------------------------------------------------------------------- |
| `--directory <path>`         | Choose the definition output folder.                                                |
| `--name <display name>`      | Supply a custom display name. Quote names containing spaces.                        |
| `--synonym <index>`          | Select a numbered name from the output of `names`.                                  |
| `--filename <filename>`      | Choose the output filename.                                                         |
| `--namespace <namespace>`    | Set the molecule's namespace.                                                       |
| `--id <resource identifier>` | Set the full identifier, such as `mypack:aspirin`.                                  |
| `--offline <saved CAS JSON>` | Read a saved CAS detail response without making a network request.                  |
| `--dry-run`                  | Validate the import and show its destination without writing a molecule definition. |
| `--overwrite`                | Allow replacement of an existing definition file.                                   |

Existing files are preserved unless you supply `--overwrite`.

### Samples and bindings

| Option | What it does |
| --- | --- |
| `--generate-item` | Adds a molecule sample to Avogadro’s creative tab after reload. |
| `--no-generate-item` | Turns off sample generation for this definition. |
| `--item <selector>` / `--fluid <selector>` | Binds an existing item or fluid. |
| `--item-tag <id>` / `--fluid-tag <id>` | Binds all matches for a tag. |
| `--material <id>` | Binds forms of an existing GregTech material. |
| `--hei-item-slot <true\|false>` | Sets whether the HEI card shows its associated item slot. |
| `--match-containers <true\|false>` | Sets whether containers holding a bound fluid also match. |

Repeat a binding flag to add another selector. Sample generation is opt-in. Use `--overwrite` to add a sample to a previously imported definition.

## Choosing a name

Use `names` to list the available names with numbered choices:

```text
names 50-78-2
```

- `--synonym 0` selects the primary name.
- `--synonym 1` selects the next listed name.
- Other indices select the corresponding listed names.
- `--name` supplies your own display name instead.

For example, in the CLI:

```text
import 50-78-2 --name Aspirin --dry-run
import 50-78-2 --name Aspirin
```

## Batch imports

`import-list` accepts a text file, a JSON array file, or an array entered directly into the command. Use dashed CAS registry numbers.

### Text file

Create `chemicals.txt` with one CAS number per line. Blank lines and lines beginning with `#` are ignored.

```text
# Substances to import
50-78-2
71-43-2
64-17-5
```

### JSON file

Create `chemicals.json` containing an array of CAS number strings:

```json
["50-78-2", "71-43-2", "64-17-5"]
```

### In-game examples

```text
/avogadro cas import-list chemicals.txt
/avogadro cas import-list chemicals.json
/avogadro cas import-list ["50-78-2","71-43-2","64-17-5"]
```

### CLI examples

```text
import-list chemicals.txt
import-list chemicals.json
import-list '["50-78-2","71-43-2","64-17-5"]'
```

Set a batch default with a flag after the list, for example `import-list chemicals.json --generate-item`. Use a JSON object when an entry needs its own settings. Each string in `options` is one command argument.

```json
[
  {"rn": "50-78-2", "options": ["--name", "Aspirin", "--no-generate-item"]},
  {"rn": "64-17-5", "options": ["--fluid", "ethanol"]},
  "71-43-2"
]
```

Entry options override batch defaults. Names, file names, full IDs and bindings belong on individual entries. Give variants of the same substance distinct output names or IDs. Use `--offline` with a single import.

Batches support up to **1,000 entries**. Identical entries are deduplicated in input order, and the list is checked before requests begin.

## Files and server publication

Default definition location:

```text
config/avogadro/server/data/imported/molecules/<name>.json
```

Original CAS detail responses:

```text
data/avogadro/cas/<CAS RN>.json
```

Retrieval and import metadata are stored separately from the original responses.

After importing, run `/avogadro reload` or reopen your local world to register the definitions. For a custom output folder, put the definition in a loaded molecule pack first. Multiplayer servers load their own definitions.

In Minecraft, click a folder link in the import output or after `cache open` to open it in your file explorer. The CLI prints the path. Use `cache clear --yes` to remove cached CAS responses and metadata while keeping imported molecule definitions.

## Status and cancellation

- `status` reports whether an operation is running.
- `cancel` requests cancellation of the current operation.
- Closing the CLI console cancels its current operation.
- For commands invoked directly outside the interactive console, use **Ctrl+C** to stop the process.

Cancellation does not remove definitions that have already been saved.

## Data terms and access

CAS data remains subject to its applicable terms. Preserve attribution and license information, and check those terms before redistributing imported data.

- [CAS Common Chemistry](https://commonchemistry.cas.org/)
- [Creative Commons Attribution–NonCommercial 4.0](https://creativecommons.org/licenses/by-nc/4.0/)
- [API access and renewal](https://www.cas.org/services/commonchemistry-api)
