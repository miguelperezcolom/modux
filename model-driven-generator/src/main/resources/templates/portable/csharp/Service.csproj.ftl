<Project Sdk="Microsoft.NET.Sdk.Web">
  <PropertyGroup>
    <TargetFramework>net10.0</TargetFramework>
    <Nullable>enable</Nullable>
    <ImplicitUsings>enable</ImplicitUsings>
    <EnableDefaultCompileItems>false</EnableDefaultCompileItems>
  </PropertyGroup>
  <ItemGroup>
    <Compile Include="Program.cs" />
<#if protectedApi>
    <Compile Include="modux_access.cs" />
    <PackageReference Include="Microsoft.IdentityModel.JsonWebTokens" Version="8.16.0" />
</#if>
<#if durable??>
    <PackageReference Include="Npgsql" Version="10.0.4" />
</#if>
<#list ops as operation>
<#if operation.rule!false>
    <Compile Include="${slug}-custom/${profile}/rules/${operation.name}.cs" />
</#if>
<#if operation.custom>
    <Compile Include="${slug}-custom/${profile}/${operation.name}.cs" />
</#if>
</#list>
  </ItemGroup>
</Project>
