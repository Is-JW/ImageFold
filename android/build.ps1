param([string]$Jdk=$env:JAVA_HOME,[string]$BuildTools,[string]$AndroidJar)
$ErrorActionPreference='Stop'
$jdk=(Resolve-Path $Jdk).Path
$bt=(Resolve-Path $BuildTools).Path
$api=(Resolve-Path $AndroidJar).Path
$out=New-Item (Join-Path $PSScriptRoot 'build') -ItemType Directory -Force
New-Item (Join-Path $PSScriptRoot '../dist') -ItemType Directory -Force | Out-Null
Push-Location $out.FullName
try {
function Run($tool,$argv){ & $tool @argv; if($LASTEXITCODE -ne 0){throw "Build failed: $tool ($LASTEXITCODE)"} }
New-Item classes,dex -ItemType Directory -Force | Out-Null
$sources=@(Get-ChildItem ../app/src -Recurse -Filter *.java | ForEach-Object FullName)
Run "$jdk/bin/javac" (@('-encoding','UTF-8','--release','8','-classpath',$api,'-d','classes')+$sources)
Run "$jdk/bin/jar" @('cf','classes.jar','-C','classes','.')
Run "$jdk/bin/java" @('-cp',"$bt/lib/d8.jar",'com.android.tools.r8.D8','--min-api','30','--lib',$api,'--output','dex','classes.jar')
Run "$bt/aapt2" @('compile','--dir','../app/res','-o','resources.zip')
Run "$bt/aapt2" @('link','resources.zip','-I',$api,'--manifest','../app/AndroidManifest.xml','-o','unsigned.apk')
Run "$jdk/bin/jar" @('uf','unsigned.apk','-C','dex','classes.dex')
Run "$bt/zipalign" @('-f','4','unsigned.apk','../../dist/ImageFold-unsigned.apk')
} finally { Pop-Location }
