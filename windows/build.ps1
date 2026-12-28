$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
    New-Item ../dist -ItemType Directory -Force | Out-Null
    $fx="$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319"
    $refs=@('WindowsBase','PresentationCore','PresentationFramework') | ForEach-Object {"/reference:$fx\WPF\$_.dll"}
    $refs+="/reference:$fx\Microsoft.VisualBasic.dll"
    $refs+="/reference:$fx\System.Xaml.dll"
    & "$fx\csc.exe" /nologo /optimize+ /platform:x64 /target:winexe /win32icon:fold.ico /win32manifest:app.manifest /out:../dist/ImageFold-Windows.exe /resource:Shell.xaml,Shell.xaml @refs Gallery.cs Monitor.cs Pixels.cs Viewer.cs MaskEditor.cs /codepage:65001
    if($LASTEXITCODE){throw 'Desktop build failed'}
}finally{Pop-Location}
