# Rules for the release build (R8).
#
# kotlinx.serialization (used by the :domain module to save machines) ships its own consumer rules,
# so none are repeated here. If a release build ever fails to read or write a machine file, check the
# kotlinx.serialization rules first, then add a -keep for the class named in the error.
