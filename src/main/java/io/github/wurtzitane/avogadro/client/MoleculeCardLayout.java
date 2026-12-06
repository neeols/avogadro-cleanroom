package io.github.wurtzitane.avogadro.client;

import io.github.wurtzitane.avogadro.Config;

/**
 * Shared recipe-card bounds for HEI's background, text, model and input handling. Names occupy a wide header beside the
 * associated item; formulas use the full width below it. Content length never reduces the configured font size. This is
 * presentation only: no molecule geometry or association is changed.
 *
 * @param width card width in GUI pixels
 * @param modelHeight model viewport height
 * @param nameLines visible name rows, with overflow retained for scrolling
 * @param formulaLines visible formula rows, with overflow retained for scrolling
 * @param nameScale configured name scale
 * @param formulaScale configured formula scale
 * @param fontHeight native font height used to reserve sufficient vertical space
 * @param itemSlot whether the header reserves room for an associated item
 */
public record MoleculeCardLayout(int width, int modelHeight, int nameLines, int formulaLines, float nameScale,
        float formulaScale, int fontHeight, boolean itemSlot) {
    /**
     * Creates a card with its traditional slot space.
     *
     * @param width card width
     * @param modelHeight model area height
     * @param nameLines visible name rows
     * @param formulaLines visible formula rows
     * @param nameScale name font scale
     * @param formulaScale formula font scale
     * @param fontHeight native font height
     */
    public MoleculeCardLayout(int width, int modelHeight, int nameLines, int formulaLines, float nameScale,
            float formulaScale, int fontHeight) {
        this(width, modelHeight, nameLines, formulaLines, nameScale, formulaScale, fontHeight, true);
    }

    /**
     * Moves text into unused slot space while keeping the card's total height and model center.
     *
     * @param visible whether the card actually contains an item slot
     * @return bounds with the requested header arrangement
     */
    public MoleculeCardLayout withItemSlot(boolean visible) {
        if (itemSlot == visible)
            return this;
        var next = new MoleculeCardLayout(width, modelHeight, nameLines, formulaLines, nameScale, formulaScale,
                fontHeight, visible);
        return new MoleculeCardLayout(width, modelHeight + modelTop() - next.modelTop(), nameLines, formulaLines,
                nameScale, formulaScale, fontHeight, visible);
    }

    /** Reads the current options so reopening the recipe browser uses saved layout changes. */
    public static MoleculeCardLayout current(int fontHeight) {
        return new MoleculeCardLayout(Config.RECIPE_CARD_WIDTH.get(), Config.RECIPE_MODEL_HEIGHT.get(),
                Config.RECIPE_NAME_LINES.get(), Config.RECIPE_FORMULA_LINES.get(),
                Config.RECIPE_NAME_SCALE.get().floatValue(), Config.RECIPE_FORMULA_SCALE.get().floatValue(),
                fontHeight);
    }

    /**
     * Fits saved preferences within the native recipe panel's available area without shrinking either font. The model
     * yields space first; on short screens fewer text rows are visible and their remaining content stays scrollable.
     * Saved preferences are unchanged. Callers reserve native chrome before supplying these bounds.
     *
     * @param availableWidth horizontal content budget, at least 100 GUI pixels
     * @param availableHeight vertical content budget, at least 96 GUI pixels
     * @return fitted presentation bounds
     */
    public MoleculeCardLayout fit(int availableWidth, int availableHeight) {
        if (availableWidth < 100 || availableHeight < 96)
            throw new IllegalArgumentException("Recipe card content area is too small");
        int fittedWidth = Math.min(width, availableWidth);
        int names = nameLines, formulas = formulaLines;
        var fitted = new MoleculeCardLayout(fittedWidth, modelHeight, names, formulas, nameScale, formulaScale,
                fontHeight, itemSlot);
        while (fitted.modelTop() + 48 + 4 > availableHeight && (names > 1 || formulas > 1)) {
            if (names > 1 && (names >= formulas || formulas == 1))
                names--;
            else
                formulas--;
            fitted = new MoleculeCardLayout(fittedWidth, modelHeight, names, formulas, nameScale, formulaScale,
                    fontHeight, itemSlot);
        }
        return new MoleculeCardLayout(fittedWidth, Math.min(modelHeight, availableHeight - fitted.modelTop() - 4),
                names, formulas, nameScale, formulaScale, fontHeight, itemSlot);
    }

    /** Header starts beyond the native item slot. */
    public int nameLeft() {
        return itemSlot ? 28 : 4;
    }

    /** Name rows leave room for the help icon and a narrow overflow scrollbar. */
    public int nameWidth() {
        return width - nameLeft() - 22;
    }

    /** Name starts at the same top inset as the native item slot. */
    public int nameTop() {
        return 4;
    }

    /** Reserved height is stable across cards, so HEI can page molecules of different name lengths. */
    public int nameHeight() {
        return (int) Math.ceil(nameLines * nameStep() - 2 * nameScale);
    }

    /** Distance between name baselines at the configured scale. */
    public float nameStep() {
        return (fontHeight + 2) * nameScale;
    }

    /** Formula rows begin below both the name allocation and the associated item. */
    public int formulaTop() {
        return itemSlot ? Math.max(28, nameTop() + nameHeight() + 4) : nameTop() + nameHeight();
    }

    /**
     * Places the formula below the name rows this molecule actually uses, close to the item. The category's reserved
     * height and model viewport remain stable between entries.
     *
     * @param usedNameRows number of visible name rows
     * @return formula's top GUI coordinate
     */
    public int formulaTop(int usedNameRows) {
        int rows = Math.clamp(usedNameRows, 0, nameLines);
        int nameBottom = nameTop() + (rows == 0 ? 0 : (int) Math.ceil(rows * nameStep() - 2 * nameScale));
        return itemSlot ? Math.max(28, nameBottom + 4) : nameBottom;
    }

    /** Full-width formula area leaves four-pixel side insets plus its overflow scrollbar. */
    public int formulaWidth() {
        return width - 12;
    }

    /** Reserved visible formula height. */
    public int formulaHeight() {
        return (int) Math.ceil(formulaLines * formulaStep() - 2 * formulaScale);
    }

    /** Distance between formula baselines at the configured scale. */
    public float formulaStep() {
        return (fontHeight + 2) * formulaScale;
    }

    /** Model begins below the complete text region with a small visual gap. */
    public int modelTop() {
        return formulaTop() + formulaHeight() + 6;
    }

    /** Model uses the card width minus the ordinary side insets. */
    public int modelWidth() {
        return width - 8;
    }

    /** Total native category height, including its lower inset. */
    public int height() {
        return modelTop() + modelHeight + 4;
    }

    /** Help icon remains in the upper-right corner regardless of card width. */
    public int helpLeft() {
        return width - 14;
    }

    /** Tests the name's scrollable region without consuming associated-item input. */
    public boolean overName(int x, int y) {
        return x >= nameLeft() && x < nameLeft() + nameWidth() + 4 && y >= nameTop() && y < nameTop() + nameHeight();
    }

    /** Tests the formula's scrollable region. */
    public boolean overFormula(int x, int y) {
        return x >= 4 && x < width - 4 && y >= formulaTop() && y < formulaTop() + formulaHeight();
    }

    /**
     * Tests only the name rows that contain visible text.
     *
     * @param x pointer X in card coordinates
     * @param y pointer Y in card coordinates
     * @param usedNameRows number of visible name rows
     * @return whether the pointer is over those rows
     */
    public boolean overName(int x, int y, int usedNameRows) {
        int rows = Math.clamp(usedNameRows, 0, nameLines);
        int height = rows == 0 ? 0 : (int) Math.ceil(rows * nameStep() - 2 * nameScale);
        return x >= nameLeft() && x < nameLeft() + nameWidth() + 4 && y >= nameTop() && y < nameTop() + height;
    }

    /**
     * Tests the formula at its text-dependent position.
     *
     * @param x pointer X in card coordinates
     * @param y pointer Y in card coordinates
     * @param usedNameRows number of visible name rows
     * @return whether the pointer is over the formula
     */
    public boolean overFormula(int x, int y, int usedNameRows) {
        return x >= 4 && x < width - 4 && y >= formulaTop(usedNameRows)
                && y < formulaTop(usedNameRows) + formulaHeight();
    }

    /** Camera input belongs to the model area; text scrolling never changes the camera. */
    public boolean overModel(int x, int y) {
        return x >= 0 && x < width && y >= modelTop() && y < height();
    }
}
