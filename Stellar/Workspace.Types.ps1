Add-Type -AssemblyName WindowsBase,PresentationCore,PresentationFramework,System.Xaml
$references = @('System','System.Core','System.Web.Extensions','System.Windows.Forms','Microsoft.CSharp','System.Drawing',
    [System.Windows.Window].Assembly.Location,
    [System.Windows.Media.Brush].Assembly.Location,
    [System.Windows.Point].Assembly.Location,
    [System.Xaml.XamlReader].Assembly.Location)
$files = 'Workspace.cs','Landscape.cs','Layout.cs','Pictures.cs','Frames.cs','Interaction.cs','Basics.cs',
    'Monitor.cs','Play.cs','Session.cs','Desktop.cs','Storage.cs','GameRoom.cs','Thermal.cs','Gear.cs' | ForEach-Object { Join-Path $PSScriptRoot $_ }
if (-not ('Stellar.Workspace' -as [type])) {
    Add-Type -Path $files -ReferencedAssemblies $references
}
