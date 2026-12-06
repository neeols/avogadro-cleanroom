package io.github.wurtzitane.avogadro.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.github.wurtzitane.avogadro.molecule.MoleculeDef;
import io.github.wurtzitane.avogadro.molecule.MoleculeLoader;
import io.github.wurtzitane.avogadro.molecule.MoleculeStructure;

/**
 * Copies or edits a molecule definition while keeping its name, matching rules, and other metadata.
 */
public final class MoleculeEdits {

    private MoleculeEdits() {}

    /**
     * Applies structure edits to a source molecule definition, producing a new modified {@link MoleculeDef}.
     *
     * @param newId the new resource identifier for the resulting molecule
     * @param source the source {@link MoleculeDef} to edit
     * @param edits the {@link StructureEdits} to apply
     * @param materialize whether to materialize templates into concrete structures when edited
     * @return a new {@link MoleculeDef} containing the applied edits
     * @throws IllegalArgumentException if attempting to edit a template preview without materialization
     */
    public static MoleculeDef apply(String newId, MoleculeDef source, StructureEdits edits, boolean materialize) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(edits, "edits");
        var id = MoleculeLoader.identifier(newId);
        var metadata = new LinkedHashMap<>(source.inspection().metadata());
        boolean template = metadata.containsKey(PolymerDefinition.METADATA_KEY)
                || metadata.containsKey(PolymerNetworkDefinition.METADATA_KEY)
                || metadata.containsKey(CrystalCell.METADATA_KEY);

        if (template && !edits.isEmpty() && !materialize) {
            throw new IllegalArgumentException(
                    "Materialize the polymer/crystal preview before editing its preview, or edit its template.");
        }

        StructureFragment sourceFragment = StructureFragment.from(source);
        StructureFragment result = edits.apply(sourceFragment).fragment();
        MoleculeStructure structure = edits.changesGeometry() ? result.toStructure(id.toString()) : source.structure();

        if (materialize && template) {
            metadata.remove(PolymerDefinition.METADATA_KEY);
            metadata.remove(PolymerNetworkDefinition.METADATA_KEY);
            metadata.remove(CrystalCell.METADATA_KEY);
            metadata.remove(MoleculeClassification.METADATA_KEY);
            metadata.remove("geometry_constraints");
            metadata.remove("geometry_annotations");
        }

        putAuthoringMetadata(metadata, result);
        String formula = edits.changesComposition() || (materialize && template)
                ? MoleculeLoader.formula(structure)
                : source.formula();
        MoleculeInspection inspection = new MoleculeInspection(source.inspection().elements(), result.configurations(),
                source.inspection().components(), metadata);

        return new MoleculeDef(id, structure, formula, source.items(), source.itemTags(), source.fluids(),
                source.fluidTags(), source.materials(), source.matchContainers(), source.name(), source.generateItem(),
                inspection, source.presentation());
    }

    /**
     * Creates a self-contained source JSON snapshot of a molecule definition, retaining template families when the
     * source has one.
     *
     * @param source the {@link MoleculeDef} to snapshot
     * @return a {@link JsonObject} representing the complete molecule specification
     */
    public static JsonObject snapshot(MoleculeDef source) {
        Objects.requireNonNull(source, "source");
        JsonObject result = new JsonObject();
        var inspection = source.inspection();
        String network = inspection.metadata().get(PolymerNetworkDefinition.METADATA_KEY);
        String polymer = inspection.metadata().get(PolymerDefinition.METADATA_KEY);
        String cell = inspection.metadata().get(CrystalCell.METADATA_KEY);

        if (network != null) {
            result.add("polymer_network", JsonParser.parseString(network).getAsJsonObject());
        } else if (polymer != null) {
            result.add("polymer", JsonParser.parseString(polymer).getAsJsonObject());
        } else {
            result.add("structure", StructureFragment.from(source).toJson());
            if (cell != null) {
                result.add("crystal", JsonParser.parseString(cell).getAsJsonObject());
            }
        }

        if (network != null || polymer != null) {
            JsonObject annotations;
            String retained = inspection.metadata().get("geometry_annotations");
            if (retained != null) {
                annotations = JsonParser.parseString(retained).getAsJsonObject();
            } else {
                annotations = new JsonObject();
                MoleculeStructure baseline = network != null
                        ? PolymerNetworkDefinition.of(source).preview(PolymerNetworkDefinition.of(source).defaults())
                                .structure()
                        : PolymerGeometry.chain(PolymerDefinition.of(source),
                                PolymerDefinition.of(source).previewUnits());
                for (int i = 0; i < source.structure().atoms().size(); i++) {
                    var annotation = source.structure().atoms().get(i).annotation();
                    if (!annotation.equals(baseline.atoms().get(i).annotation())) {
                        JsonObject atom = new JsonObject();
                        annotation.write(atom);
                        annotations.add(Integer.toString(i), atom);
                    }
                }
            }
            if (!annotations.entrySet().isEmpty())
                result.add("atom_annotations", annotations);
            String constraints = inspection.metadata().get("geometry_constraints");
            if (constraints != null)
                result.add("constraints", JsonParser.parseString(constraints));
        }
        if (!source.structure().isotopeMasses().isEmpty()) {
            JsonObject masses = new JsonObject();
            source.structure().isotopeMasses().forEach((index, value) -> masses.addProperty(index.toString(), value));
            result.add("atom_isotopes", masses);
        }
        if (!source.structure().stereochemistry().isEmpty()) {
            JsonObject stereo = new JsonObject();
            source.structure().stereochemistry()
                    .forEach((index, value) -> stereo.addProperty(index.toString(), value.name()));
            result.add("stereochemistry", stereo);
        }
        result.add("presentation", source.presentation().values());
        strings(result, "molecule_tags", source.presentation().tags().stream().sorted().toList());
        result.addProperty("formula", source.formula());
        if (source.name() != null) {
            result.addProperty("name", source.name());
        }
        result.addProperty("generate_item", source.generateItem());
        result.addProperty("match_containers", source.matchContainers());

        strings(result, "items", source.items());
        strings(result, "item_tags", source.itemTags());
        strings(result, "fluids", source.fluids());
        strings(result, "fluid_tags", source.fluidTags());
        strings(result, "materials", source.materials());

        JsonObject elements = new JsonObject();
        inspection.elements().forEach((symbol, configuration) -> elements.add(symbol, configuration.toJson()));
        if (!elements.entrySet().isEmpty()) {
            result.add("elements", elements);
        }

        // Network per-atom configurations belong to its templates; flattened preview indices are unstable.
        if (polymer != null && !inspection.atoms().isEmpty()) {
            JsonObject configurations = new JsonObject();
            inspection.atoms()
                    .forEach((index, configuration) -> configurations.add(index.toString(), configuration.toJson()));
            result.add("atom_configurations", configurations);
        }

        strings(result, "components", inspection.components().stream().map(Object::toString).toList());

        JsonObject metadata = new JsonObject();
        inspection.metadata().forEach(metadata::addProperty);
        if (!metadata.entrySet().isEmpty()) {
            result.add("inspection", metadata);
        }

        return result;
    }

    /**
     * Reapplies definition-level geometry targets and annotation overrides to an adjustable template realization.
     * Indices address the chosen finite expansion; invalid indices or incompatible topology reject that request.
     *
     * @param source definition carrying retained postprocessing metadata
     * @param geometry complete newly expanded geometry
     * @return adjusted geometry with complete fragment annotations
     */
    public static MoleculeStructure preparePreview(MoleculeDef source, MoleculeStructure geometry) {
        var metadata = source.inspection().metadata();
        String annotations = metadata.get("geometry_annotations");
        if (annotations != null) {
            var values = new LinkedHashMap<Integer, io.github.wurtzitane.avogadro.molecule.AtomAnnotation>();
            for (var entry : JsonParser.parseString(annotations).getAsJsonObject().entrySet()) {
                int index = Integer.parseInt(entry.getKey());
                if (index >= geometry.atoms().size())
                    throw new IllegalArgumentException("Template annotation index outside selected preview");
                values.put(index, io.github.wurtzitane.avogadro.molecule.AtomAnnotation
                        .fromJson(entry.getValue().getAsJsonObject(), geometry.atoms().get(index).element().symbol()));
            }
            geometry = geometry.withAtomAnnotations(values);
        }
        String constraints = metadata.get("geometry_constraints");
        return constraints == null
                ? geometry
                : StructureConstraints.fromJson(JsonParser.parseString(constraints).getAsJsonArray()).apply(geometry);
    }

    /**
     * Injects authoring metadata (attachments and link capacities) into the metadata map.
     *
     * @param metadata the metadata map to update
     * @param result the structure fragment providing attachments and capacities
     */
    static void putAuthoringMetadata(java.util.Map<String, String> metadata, StructureFragment result) {
        metadata.remove(StructureFragment.ATTACHMENTS_METADATA_KEY);
        metadata.remove(StructureFragment.CAPACITIES_METADATA_KEY);

        if (!result.attachments().isEmpty()) {
            JsonObject names = new JsonObject();
            result.attachments().forEach(names::addProperty);
            metadata.put(StructureFragment.ATTACHMENTS_METADATA_KEY, names.toString());
        }

        if (!result.randomLinkCapacities().isEmpty()) {
            JsonObject capacities = new JsonObject();
            new java.util.TreeMap<>(result.randomLinkCapacities())
                    .forEach((index, capacity) -> capacities.addProperty(index.toString(), capacity));
            metadata.put(StructureFragment.CAPACITIES_METADATA_KEY, capacities.toString());
        }
    }

    /**
     * Helper method to serialize a list of strings into a JSON array property.
     *
     * @param result the parent {@link JsonObject}
     * @param key the property key
     * @param values the list of string values
     */
    private static void strings(JsonObject result, String key, List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        result.add(key, array);
    }
}
