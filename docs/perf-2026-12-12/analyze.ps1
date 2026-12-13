$ErrorActionPreference = 'Stop'
$records = [System.Collections.Generic.List[object]]::new()
$configuration = $null
$phase = $null
$firstSample = $true
Get-Content -LiteralPath (Join-Path $PSScriptRoot 'plasma-perf.jsonl') | ForEach-Object {
    try { $entry = $_ | ConvertFrom-Json -ErrorAction Stop } catch { return }
    if ($entry.event -eq 'test_marker') {
        $configuration = $entry.configuration
        $phase = $entry.phase
        $firstSample = $true
        return
    }
    if ($entry.event -ne 'perf_sample' -or -not $configuration -or $phase -eq 'complete') { return }
    # The first window following a marker can contain time from the prior phase.
    if ($firstSample) { $firstSample = $false; return }
    if ($entry.transitionWindow) { return }
    $expected = switch ($configuration) {
        'glow_off' { 'True,False,False,False' }
        'gradient_off' { 'False,True,False,False' }
        { $_ -in 'simple_fixed4','trimmed_fixed4','full_ribbon_fixed4' } { 'False,False,True,False' }
        'textured_fixed4' { 'False,False,True,False' }
        'full_glow_fixed4' { 'False,False,True,False' }
        'no_glow_fixed4' { 'True,False,True,False' }
        'fixed_count' { 'False,False,True,False' }
        'deformation_off' { 'False,False,False,True' }
        default { 'False,False,False,False' }
    }
    $renderer = if ($entry.schemaVersion -eq 1) { 'LEGACY_STROKES' }
        elseif ($entry.schemaVersion -in 2,3) { $entry.config.renderer }
        else { throw "Unknown PlasmaPerf schema" }
    $target = if ($configuration -eq 'textured_fixed4') { 'TEXTURED_RIBBON' } else { 'LEGACY_STROKES' }
    if ($configuration -eq 'trimmed_fixed4') { $target = 'TRIMMED_GLOW' }
    if ($configuration -eq 'full_ribbon_fixed4') { $target = 'FULL_RIBBON' }
    if ($configuration -eq 'simple_fixed4') { $target = 'TEXTURED_RIBBON' }
    if ([bool]$entry.config.simpleCore -ne ($configuration -eq 'simple_fixed4')) { throw "Unexpected core" }
    if ($renderer -ne $target) { throw "Unexpected renderer during $configuration / $phase" }
    $actual = @($entry.config.glowOff,$entry.config.gradientOff,$entry.config.fixedArcCount,$entry.config.deformationOff) -join ','
    if ($actual -ne $expected) { throw "Unexpected configuration during $configuration / $phase" }
    $valid = switch ($phase) {
        'idle' { -not $entry.draggingSeen -and -not $entry.returningSeen -and $entry.distanceDp -lt 0.1 }
        'near_hold' { $entry.isDragging -and -not $entry.positionChanged -and -not $entry.returningSeen -and $entry.distanceRadius -gt 0.18 -and $entry.distanceRadius -lt 0.25 }
        'far_hold' { $entry.isDragging -and -not $entry.positionChanged -and -not $entry.returningSeen -and $entry.distanceRadius -gt 1.25 -and $entry.distanceRadius -lt 1.35 }
        'far_hold_after_move' { $entry.isDragging -and -not $entry.positionChanged -and -not $entry.returningSeen -and $entry.distanceRadius -gt 1.25 -and $entry.distanceRadius -lt 1.35 }
        'far_move' { $entry.isDragging -and $entry.positionChanged -and -not $entry.returningSeen }
        default { $false }
    }
    if ($valid) {
        $records.Add([PSCustomObject]@{ Configuration=$configuration; Phase=$phase; Sample=$entry })
    }
}
$summary = foreach ($group in ($records | Group-Object Configuration,Phase)) {
    $samples = @($group.Group.Sample)
    $duration = ($samples | Measure-Object windowMs -Sum).Sum
    $intervals = ($samples | Measure-Object intervalCount -Sum).Sum
    [PSCustomObject]@{
        Configuration=$group.Group[0].Configuration
        Phase=$group.Group[0].Phase
        Windows=$samples.Count
        FPS=[math]::Round($intervals*1000/$duration,2)
        MeanMs=[math]::Round($duration/$intervals,2)
        P95WindowMin=[math]::Round(($samples | Measure-Object p95CallbackMs -Minimum).Minimum,2)
        P95WindowMax=[math]::Round(($samples | Measure-Object p95CallbackMs -Maximum).Maximum,2)
        MaxMs=[math]::Round(($samples | Measure-Object maxCallbackMs -Maximum).Maximum,2)
        EnhancedMin=($samples | Measure-Object activeEnhancedArcs -Minimum).Minimum
        EnhancedMax=($samples | Measure-Object activeEnhancedArcs -Maximum).Maximum
        CountChangingWindows=@($samples | Where-Object arcCountChanged).Count
        DistanceDp=[math]::Round(($samples | Measure-Object distanceDp -Average).Average,2)
    }
}
$summary | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 (Join-Path $PSScriptRoot 'summary.json')
$summary | Format-Table -AutoSize
