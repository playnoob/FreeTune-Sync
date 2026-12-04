import os

# 1. MusicPlayerManager.kt
file_mpm = "./app/src/main/java/com/example/player/MusicPlayerManager.kt"
with open(file_mpm, "r") as f:
    c = f.read()
if "private var isPrepared = false" not in c:
    c = c.replace("private var mediaPlayer: MediaPlayer? = null", "private var mediaPlayer: MediaPlayer? = null\n    private var isPrepared = false")
with open(file_mpm, "w") as f:
    f.write(c)


# 2. MusicViewModel.kt
file_vm = "./app/src/main/java/com/example/ui/viewmodel/MusicViewModel.kt"
with open(file_vm, "r") as f:
    c2 = f.read()

if "var backendUrl" not in c2:
    if "import androidx.compose.runtime.mutableStateOf" not in c2:
        c2 = "import androidx.compose.runtime.mutableStateOf\nimport androidx.compose.runtime.getValue\nimport androidx.compose.runtime.setValue\n" + c2
    c2 = c2.replace("class MusicViewModel(", "class MusicViewModel(\n")
    # find where class MusicViewModel starts
    idx = c2.find("class MusicViewModel")
    idx2 = c2.find("{", idx) + 1
    c2 = c2[:idx2] + "\n    var backendUrl by mutableStateOf(\"\")\n" + c2[idx2:]
    
    # fix importSpotifyPlaylist
    if "fun importSpotifyPlaylist(urlOrText: String)" in c2:
        c2 = c2.replace("fun importSpotifyPlaylist(urlOrText: String)", "fun importSpotifyPlaylist(urlOrText: String, backendOverride: String = backendUrl)")
        c2 = c2.replace("val created = repository.importSpotifyPlaylist(urlOrText)", "val created = repository.importSpotifyPlaylist(urlOrText, backendOverride)")
        
with open(file_vm, "w") as f:
    f.write(c2)

# 3. SpotifyImportScreen.kt
file_ui = "./app/src/main/java/com/example/ui/screens/SpotifyImportScreen.kt"
with open(file_ui, "r") as f:
    c3 = f.read()

# I added the input field incorrectly, let's fix it.
# The error was: @Composable invocations can only happen from the context of a @Composable function
# Wait, `placeholder = { Text("Python Server URL...") }` was in the original patch.
# If it's inside `item { Column { ... } }`, it is a Composable context. But `placeholder` lambda is `@Composable`.
# Why did it fail? "e: file:///.../SpotifyImportScreen.kt:192:37 @Composable invocations can only happen from the context of a @Composable function"
# Let's see the error line context.
