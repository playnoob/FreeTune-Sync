import os

file_vm = "./app/src/main/java/com/example/ui/viewmodel/MusicViewModel.kt"
with open(file_vm, "r") as f:
    c2 = f.read()

# remove bad imports at the top
c2 = c2.replace("import androidx.compose.runtime.mutableStateOf\nimport androidx.compose.runtime.getValue\nimport androidx.compose.runtime.setValue\npackage", "package")

# add them after package
c2 = c2.replace("package com.example.ui.viewmodel", "package com.example.ui.viewmodel\n\nimport androidx.compose.runtime.mutableStateOf\nimport androidx.compose.runtime.getValue\nimport androidx.compose.runtime.setValue")

with open(file_vm, "w") as f:
    f.write(c2)

print("Fixed imports")
