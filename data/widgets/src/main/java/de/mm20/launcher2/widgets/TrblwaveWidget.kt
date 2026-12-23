package de.mm20.launcher2.widgets

import android.content.Context
import de.mm20.launcher2.database.entities.PartialWidgetEntity
import java.util.UUID

/** The sound of the trblwave equalizer app, with its on/off and Normal buttons */
data class TrblwaveWidget(
    override val id: UUID,
) : Widget() {
    override fun toDatabaseEntity(): PartialWidgetEntity = PartialWidgetEntity(id = id, type = Type, config = "")

    override fun getLabel(context: Context): String = context.getString(R.string.widget_name_trblwave)

    companion object {
        const val Type = "trblwave"
    }
}
