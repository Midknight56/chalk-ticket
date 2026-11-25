# R8 keeps what kotlinx.serialization and Firebase ask for through their own consumer rules.

# Typed answers from the model on the phone: the library builds the name of X_MlKitCompanion from the run time name
# of X, so X keeps its name. The typedAnswerNames task in build.gradle.kts checks it after each release build.
-if class **_MlKitCompanion
-keepnames class <1>
