$script = "C:\Users\Administrator\.gemini\config\skills\pixel-emoji-8x8\scripts\render-emoji.mjs"
$base = "e:\desgraciamon mods\badges\server_pack"
$total = 0
foreach ($pair in @(
  @("hitos_roles_gym_reg.json","out_general"),
  @("legendarios.json","out_legendarios"),
  @("tipos_maestria.json","out_tipos")
)) {
  Write-Host "=== $($pair[0]) ==="
  $cur = ""
  node $script "$base\$($pair[0])" "$base\$($pair[1])" 2>&1 | ForEach-Object {
    $l = "$_"
    if ($l -match "^✓|^✗|errores|^\s+- ") { Write-Host $l }
    elseif ($l -match "^[a-z0-9_]+\s+\\u") { $cur = ($l -split '\s+')[0] }
    elseif ($l -match "⚠" -and $l -notmatch "columnas vacías") { $total++; Write-Host "  $cur -> $($l.Trim())" }
  }
}
Write-Host "TOTAL non-margin warnings: $total"
node "$base\build-preview-sheets.mjs"
