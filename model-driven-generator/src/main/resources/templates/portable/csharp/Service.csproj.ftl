<Project Sdk="Microsoft.NET.Sdk.Web">
  <PropertyGroup>
    <TargetFramework>net10.0</TargetFramework>
    <Nullable>enable</Nullable>
    <ImplicitUsings>enable</ImplicitUsings>
    <EnableDefaultCompileItems>false</EnableDefaultCompileItems>
  </PropertyGroup>
  <ItemGroup>
    <Compile Include="Program.cs" />
<#list ops as operation>
<#if operation.custom>
    <Compile Include="${slug}-custom/${profile}/${operation.name}.cs" />
</#if>
</#list>
  </ItemGroup>
</Project>
