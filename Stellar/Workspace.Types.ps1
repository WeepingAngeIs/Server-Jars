Add-Type -AssemblyName WindowsBase,PresentationCore,PresentationFramework,System.Xaml
$references = @('System','System.Core','System.Web.Extensions',
    [System.Windows.Window].Assembly.Location,
    [System.Windows.Media.Brush].Assembly.Location,
    [System.Windows.Point].Assembly.Location,
    [System.Xaml.XamlReader].Assembly.Location)
$files = 'Workspace.cs','Landscape.cs','Layout.cs','Pictures.cs','Frames.cs','Interaction.cs','Basics.cs' | ForEach-Object { Join-Path $PSScriptRoot $_ }
if (-not ('Stellar.Workspace' -as [type])) {
    Add-Type -Path $files -ReferencedAssemblies $references
}
