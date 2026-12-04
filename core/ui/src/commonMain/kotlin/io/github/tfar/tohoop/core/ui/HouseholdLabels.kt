package io.github.tfar.tohoop.core.ui

import io.github.tfar.tohoop.core.model.Effort
import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.effort_big
import io.github.tfar.tohoop.core.ui.resources.effort_quick
import io.github.tfar.tohoop.core.ui.resources.section_baby_pet
import io.github.tfar.tohoop.core.ui.resources.section_bakery
import io.github.tfar.tohoop.core.ui.resources.section_dairy
import io.github.tfar.tohoop.core.ui.resources.section_drinks
import io.github.tfar.tohoop.core.ui.resources.section_frozen
import io.github.tfar.tohoop.core.ui.resources.section_household
import io.github.tfar.tohoop.core.ui.resources.section_meat_fish
import io.github.tfar.tohoop.core.ui.resources.section_other
import io.github.tfar.tohoop.core.ui.resources.section_pantry
import io.github.tfar.tohoop.core.ui.resources.section_personal_care
import io.github.tfar.tohoop.core.ui.resources.section_produce
import io.github.tfar.tohoop.core.ui.resources.section_snacks
import org.jetbrains.compose.resources.StringResource

/** The name of a grocery section in the current language (ADR-0045). */
public fun GrocerySection.label(): StringResource =
    when (this) {
        GrocerySection.PRODUCE -> Res.string.section_produce
        GrocerySection.BAKERY -> Res.string.section_bakery
        GrocerySection.DAIRY -> Res.string.section_dairy
        GrocerySection.MEAT_FISH -> Res.string.section_meat_fish
        GrocerySection.FROZEN -> Res.string.section_frozen
        GrocerySection.PANTRY -> Res.string.section_pantry
        GrocerySection.SNACKS -> Res.string.section_snacks
        GrocerySection.DRINKS -> Res.string.section_drinks
        GrocerySection.HOUSEHOLD -> Res.string.section_household
        GrocerySection.PERSONAL_CARE -> Res.string.section_personal_care
        GrocerySection.BABY_PET -> Res.string.section_baby_pet
        GrocerySection.OTHER -> Res.string.section_other
    }

/** "Quick" or "Big" (ADR-0051). */
public fun Effort.label(): StringResource =
    when (this) {
        Effort.QUICK -> Res.string.effort_quick
        Effort.BIG -> Res.string.effort_big
    }
