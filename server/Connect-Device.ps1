param([int]$ApiPort=8088)
$adb=Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
& $adb devices
& $adb reverse "tcp:$ApiPort" "tcp:$ApiPort"
if($LASTEXITCODE -ne 0) { throw 'Start the emulator or connect an authorized USB device, then run this script again.' }
