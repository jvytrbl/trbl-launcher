package de.mm20.launcher2.widgets

import android.content.Context
import de.mm20.launcher2.database.entities.PartialWidgetEntity
import java.util.UUID

/** Battery, storage, memory, connections and screen time at a glance */
data class PhoneStatusWidget(
    override val id: UUID,
) : Widget() {
    override fun toDatabaseEntity(): PartialWidgetEntity = PartialWidgetEntity(id = id, type = Type, config = "")

    override fun getLabel(context: Context): String = context.getString(R.string.widget_name_phone_status)

    companion object {
        const val Type = "phone_status"
    }
}
