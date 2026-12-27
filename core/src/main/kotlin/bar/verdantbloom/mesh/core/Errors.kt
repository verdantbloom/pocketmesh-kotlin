package bar.verdantbloom.mesh.core

/** Error codes shared by every pocketmesh app. */
object ErrorCode {
    const val INVALID = "E_INVALID"
}

/** A problem with a document. [message] is meant to be shown to the user as it is. */
class MeshException(val code: String, message: String, cause: Throwable? = null) : Exception(message, cause)

/** An edit that cannot be done right now. [message] is meant to be shown to the user as it is. */
class EditException(message: String) : Exception(message)
