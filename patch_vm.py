import os
import re

file_vm = "./app/src/main/java/com/example/ui/viewmodel/MusicViewModel.kt"
with open(file_vm, "r") as f:
    content = f.read()

if "backendUrl" not in content:
    content = content.replace("var importResult by mutableStateOf<String?>(null)", "var importResult by mutableStateOf<String?>(null)\n    var backendUrl by mutableStateOf(\"\")")
    
    # replace importSpotifyPlaylist signature
    # find: fun importSpotifyPlaylist(urlOrText: String) {
    if "fun importSpotifyPlaylist(urlOrText: String)" in content:
        content = content.replace("fun importSpotifyPlaylist(urlOrText: String) {", "fun importSpotifyPlaylist(urlOrText: String, backendOverride: String = backendUrl) {")
        
        # update repository call
        content = content.replace("val playlist = repository.importSpotifyPlaylist(urlOrText)", "val playlist = repository.importSpotifyPlaylist(urlOrText, backendOverride)")
        
        with open(file_vm, "w") as f:
            f.write(content)

file_repo = "./app/src/main/java/com/example/data/repository/MusicRepository.kt"
with open(file_repo, "r") as f:
    content_repo = f.read()

if "backendUrl: String" not in content_repo:
    content_repo = content_repo.replace("suspend fun importSpotifyPlaylist(inputUrlOrText: String): PlaylistEntity = withContext(Dispatchers.IO) {", "suspend fun importSpotifyPlaylist(inputUrlOrText: String, backendUrl: String = \"\"): PlaylistEntity = withContext(Dispatchers.IO) {")
    
    # use backend if available
    patch_repo = """
        val parsed = if (backendUrl.isNotBlank() && backendUrl.startsWith("http")) {
            geminiService.getSongsFromBackend(backendUrl.trim().removeSuffix("/"), inputUrlOrText) ?: geminiService.parseSpotifyOrText(inputUrlOrText)
        } else {
            geminiService.parseSpotifyOrText(inputUrlOrText)
        }
"""
    content_repo = content_repo.replace("val parsed = geminiService.parseSpotifyOrText(inputUrlOrText)", patch_repo.strip())
    
    with open(file_repo, "w") as f:
        f.write(content_repo)


file_ui = "./app/src/main/java/com/example/ui/screens/SpotifyImportScreen.kt"
with open(file_ui, "r") as f:
    content_ui = f.read()

if "backendUrl" not in content_ui:
    # Add input field
    input_field = """
                OutlinedTextField(
                    value = viewModel.backendUrl,
                    onValueChange = { viewModel.backendUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Python Server URL (e.g. https://xxxx.ngrok-free.app)", color = TextMuted) },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SpotifyGreen, unfocusedBorderColor = DarkSurfaceVariant,
                        focusedContainerColor = DarkSurface, unfocusedContainerColor = DarkSurface,
                        focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary
                    ),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(12.dp))
"""
    content_ui = content_ui.replace("OutlinedTextField(", input_field + "                OutlinedTextField(")
    
    with open(file_ui, "w") as f:
        f.write(content_ui)

print("Patched VM, Repo, and UI")
